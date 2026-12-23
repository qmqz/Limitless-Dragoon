"""python run.py name=tour[@mod,...] ... hidden isolated runs, two at a time"""
import os,shutil,subprocess,sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
S=Path(__file__).resolve().parent; root=Path(r'C:/Users/Seraphim/Desktop/legend of dragoon modding'); game=root/'Severed-Chains-Source'; J=root/'Severed Chains/jdk25/bin'
P=f"{S/'probe'};{S/'eng/lod-game-snapshot.jar'};{S/'eng/libs'}/*"
def build():
    c=S/'probe'; shutil.rmtree(c,ignore_errors=True); c.mkdir(); q=S/'probesrc'; q.mkdir(exist_ok=True)
    show=lambda p:(S/'src'/p).read_text(encoding='utf-8')
    (q/'SdlWindow.java').write_text(show('src/main/java/legend/core/platform/SdlWindow.java').replace('SDL_ShowWindow(this.window);','').replace('    SDL_GL_SwapWindow(this.window);','    if(beforeSwap != null) beforeSwap.run();\n    SDL_GL_SwapWindow(this.window);').replace('public class SdlWindow extends Window {','public class SdlWindow extends Window {\n  public static Runnable beforeSwap;'),encoding='utf-8')
    g=show('src/main/java/legend/core/GameEngine.java'); assert 'Unpacker.unpack();' in g
    g=g.replace('Unpacker.unpack();','if(!Files.isRegularFile(Path.of("files/version"))) throw new UnpackerException("Missing private cache");')
    g='\n'.join(l for l in g.splitlines() if not any(t in l for t in('new ScriptPatcher(','DISCORD.init();','DISCORD.destroy();')))
    (q/'GameEngine.java').write_text(g,encoding='utf-8')
    subprocess.run([J/'javac.exe','-nowarn','-proc:none','-cp',P,'-d',c,q/'SdlWindow.java',q/'GameEngine.java',root/'VFX/World/work/Updater.java'],check=True)
    h=S/'helper'; shutil.rmtree(h,ignore_errors=True)
    subprocess.run([J/'javac.exe','-nowarn','-proc:none','-cp',P,'-d',h,S/'Shots.java'],check=True)
    (h/'battle_shots/lang').mkdir(parents=True); (h/'battle_shots/lang/en.lang').write_text('battle_shots.name=Shots\n')
    subprocess.run([J/'jar.exe','--create','--file',S/'Shots.jar','-C',h,'.'],check=True)
def one(a):
    name,tour=a.split('='); d=S/'game'/name; (d/'mods').mkdir(parents=True,exist_ok=True); (d/'saves').mkdir(exist_ok=True)
    links={n:game/n for n in('files','patches','isos','Disc1-4K','Discs2-4-4K','ArenaHD')}|{n:S/'src'/n for n in('gfx','lang')}
    for n,t in links.items():
        if not (d/n).exists(): subprocess.run(['cmd','/c','mklink','/J',str(d/n),str(t)],check=True,stdout=subprocess.DEVNULL)
    for n in('credits.txt','gamecontrollerdb.txt','log4j2.xml'): shutil.copy2(S/'src'/n,d/n)
    for n in('config.conf','config.dcnf'): shutil.copy2(game/n,d/n)
    s=d/'config.conf'; s.write_text(s.read_text().replace('window_width=960','window_width=1280'))
    c=d/'config.dcnf'; c.write_bytes(c.read_bytes().replace(b'lod_core:fullscreen\x01\x00\x00\x00\x01',b'lod_core:fullscreen\x01\x00\x00\x00\x00').replace(b'\x03_8K',b'\x03_4K'))
    for p in (d/'mods').glob('*.jar'): p.unlink()
    if 'pub' in name:
        L=[game/'mods/ArenaHD-v13.jar',game/'mods/Transitions-v02.jar']+[game/'bundled-mods'/n for n in('WorldFX-v06.jar','HDMenus-v09.jar','HDParty-v01.jar')]+([S/'WaterFX-v04.jar'] if 'wet' in name else [])
        for p in L: shutil.copy2(p,d/'mods'/p.name)
    for p in ([] if 'pub' in name else (game/'mods').glob('*.jar')):
        if "full" not in name and p.name.startswith(('ArenaHD','Discs2-4NPCs','BattleActors','Disc1NPCs','Endiness','SummonFX','DonauCity')): continue
        if p.name.startswith('WaterFX') and not name.startswith('before'): p=S/'WaterFX-v04.jar'
        shutil.copy2(p,d/'mods'/p.name) if p.parent==S else os.link(p,d/'mods'/p.name)
    shutil.copy2(S/'Shots.jar',d/'mods/Shots.jar')
    out=S/'out'/name; out.mkdir(parents=True,exist_ok=True); log=d/'run.log'
    with log.open('wb') as f:
        try: subprocess.run([J/'java.exe',f'-Dshots.output={out}',f'-Dshots.tour={tour}','-Dshots.world=false',f'-Dshots.off={str(name.startswith("off")).lower()}','-Dshots.effects='+('playstation_look' if 'psx' in name else 'glow,colours,smooth_edges,sharpen,film_look' if 'fx' in name else ''),f'-Dshots.overlay={str("lay" in name).lower()}',f'-Dshots.new={str("new" in name).lower()}',f'-Dshots.toggle={str("toggle" in name).lower()}',f'-Dshots.perf={str(name.startswith("perf")).lower()}','-Dshots.chapter=0',f'-Ddisc1.textures={game}/Disc1-4K',f'-Dlater.textures={game}/Discs2-4-4K',f'-Darena.textures={game}/ArenaHD','-Xmx3G','-Djoml.fastmath','-Djoml.sinLookup','-Djoml.useMathFma','--add-opens=java.base/java.util=ALL-UNNAMED','--add-exports=java.base/jdk.internal.misc=ALL-UNNAMED','--enable-native-access=ALL-UNNAMED','-cp',P,'legend.game.MainWindows'],cwd=d,stdout=f,stderr=subprocess.STDOUT,env={**os.environ,'ALSOFT_DRIVERS':'null','SDL_AUDIODRIVER':'dummy'},timeout=int(os.environ.get("T","60")))
        except subprocess.TimeoutExpired: print(name,'TIMEOUT')
    t=log.read_text(errors='replace').splitlines()
    print('==',name,len(t),'\n'.join(l[:260] for l in t if any(k in l for k in('SKIP','SHOTS_END','Water','Exception',' ERROR','WARN')))[:3000])
if '--build' in sys.argv: build()
with ThreadPoolExecutor(int(os.environ.get("N","2"))) as p: list(p.map(one,[a for a in sys.argv[1:] if '=' in a]))
