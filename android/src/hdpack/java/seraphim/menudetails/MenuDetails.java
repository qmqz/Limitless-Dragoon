package seraphim.menudetails;

import java.io.*;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.*;
import legend.core.gpu.Bpp;
import legend.core.renderer.*;
import legend.game.inventory.screens.*;
import legend.game.inventory.screens.controls.*;
import legend.game.modding.events.RenderEvent;
import legend.game.saves.SeveredSavedGame;
import legend.game.submap.*;
import legend.game.title.Ttle;
import legend.game.types.*;
import org.joml.Vector3f;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;
import org.lwjgl.system.MemoryUtil;
import static legend.core.GameEngine.*;
import static legend.game.EngineStates.currentEngineState_8004dd04;
import static legend.game.Menus.uiFile_800bdc3c;
import static legend.game.SItem.menuStack;

@Mod(id="menu_details",version="^3.0.0")
public final class MenuDetails {
    private static final String DISC="files/SECT/DRGN0.BIN/";
    private static final String MARK="tm.png", LEGAL="copyright.png", END="end.png",
        UI="checks.png", RELIEF="seraphim/title/title.png";
    private static final Path MODS=Path.of("mods");
    private static final boolean TRACE=Boolean.getBoolean("menudetails.trace");
    private static Field batch, mesh, start, tex, colour, screens, box, relief, save, cardTexture, cardMesh,
        end, lettering, stage, tm, copyright;
    private static boolean inside,disabled;
    private static TitleFire fire;
    private static final Map<String,Texture> images=new HashMap<>();
    private static final Set<String> skipped=new HashSet<>();
    private static final Map<String,Boolean> defaultFile=new HashMap<>();
    private static final Map<SeveredSaveCard,String[]> cards=new WeakHashMap<>();
    private static final Map<Region,Obj> pieces=new HashMap<>();
    private static Obj endQuad,faceQuad;
    private record Region(int x,int y,int w,int h) {}
    private static Field field(Class<?> owner,String name)throws ReflectiveOperationException{
        var f=owner.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }
    static void bind()throws ReflectiveOperationException{
        batch=field(RenderEngine.class,"mainBatch");
        mesh=field(QueuedModel.class,"obj");
        start=field(QueuedModel.class,"startVertex");
        tex=field(QueuedModel.class,"textures");
        colour=field(QueuedModel.class,"colour");
        screens=field(MenuStack.class,"screens");
        box=field(Checkbox.class,"obj");
        relief=field(CreditsScreen.class,"backgroundTex");
        save=field(SeveredSaveCard.class,"savedGame");
        cardTexture=field(SeveredSaveCard.class,"texture");
        cardMesh=field(SeveredSaveCard.class,"obj");
        end=field(RetailSubmap.class,"theEnd_800d4bd0");
        lettering=field(TheEndEffectDatab0.class,"text");
        stage=field(Ttle.class,"loadingStage");
        tm=field(Ttle.class,"trademarkTex");
        copyright=field(Ttle.class,"copyrightTex");
    }
    public MenuDetails(){
        try{
            Stock.init();
            bind();
            if(stock(DISC+"5719") && stock(DISC+"5718/7") && stock(DISC+"5718/8")
                && stock(DISC+"5718/9") && stock(DISC+"5718/10"))fire=new TitleFire();
            EVENTS.register(this);
        }catch(ReflectiveOperationException|IOException|RuntimeException ex){fail(ex);}
    }
    private static void fail(Exception ex){
        disabled=true;
        System.err.println("MenuDetails disabled, retaining native draws. "+ex);
    }
    private static boolean stock(String path){
        return defaultFile.computeIfAbsent(path,p->Stock.original(Path.of("."),p));
    }
    private static Texture load(String key,int width,int height,boolean persistent){
        if(skipped.contains(key))return null;
        try{
            byte[] data;
            if(key.equals(RELIEF))data=Stock.fromMod(MODS,Stock.TITLE,key);
            else if(key.startsWith(Stock.PORTRAITS))data=Stock.fromMod(MODS,Stock.MENU,key);
            else try(var in=Stock.resource(key)){data=in.readAllBytes();}
            var bytes=MemoryUtil.memAlloc(data.length);
            try{
                bytes.put(data).flip();
                var out=Texture.create("MenuDetails "+key,t->{
                    t.png(bytes);t.minFilter(true);t.magFilter(true);t.wrapS(false);t.wrapT(false);
                });
                if(!(key.equals(RELIEF)?seraphim.pixel.Art.fits(out,width,height):(out.width==width && out.height==height))){
                    out.delete();throw new IOException("Unexpected dimensions for "+key);
                }
                out.persistent=persistent;
                if(TRACE)System.out.println("MENU_DETAILS "+key+" "+out.width+"x"+out.height);
                return out;
            }finally{MemoryUtil.memFree(bytes);}
        }catch(IOException|RuntimeException ex){
            skipped.add(key);
            System.err.println("MenuDetails keeping original "+key+" "+ex);
            return null;
        }
    }
    private static Texture cached(String key,int w,int h){
        return images.computeIfAbsent(key,k->load(k,w,h,true));
    }
    private static void release(String key){
        var image=images.remove(key);
        if(image!=null)image.delete();
    }
    // Stage 2 is set by Ttle.loadTextures(), before the first visible draw.
    // Keep the original quads, colour multipliers, additive blend and deletion path.
    private static void swap(Ttle title,Field field,String name,String key,int w,int h,int scale)throws IllegalAccessException{
        var old=(Texture)field.get(title);
        if(old==null || !name.equals(old.name)||old.width!=w||old.height!=h)return;
        var replacement=load(key,w*scale,h*scale,false);
        if(replacement==null)return;
        try{field.set(title,replacement);}
        catch(IllegalAccessException|RuntimeException ex){replacement.delete();throw ex;}
        old.delete();
    }
    // Follow the same callback chain as HDDialogue and BattleText. Menu screens
    // and script-driven draws queue after RenderEvent. No other callback is lost.
    @EventListener public void render(RenderEvent event){
        if(disabled)return;
        try{
            if(currentEngineState_8004dd04 instanceof Ttle title && stage.getInt(title)==2){
                if(stock(DISC+"5718/4"))swap(title,tm,"Trademark",MARK,16,8,16);
                if(stock(DISC+"5718/5")&&stock(DISC+"5718/6"))swap(title,copyright,"Copyright",LEGAL,368,32,8);
            }
            if(fire!=null)fire.update(currentEngineState_8004dd04,(RenderBatch)batch.get(RENDERER),mesh);
            if(inside)return;
            class Late implements Runnable{
                Runnable previous;
                public void run(){
                    inside=true;
                    try{previous.run();}finally{inside=false;}
                    if(!disabled)try{finish();}catch(ReflectiveOperationException|RuntimeException ex){fail(ex);}
                }
            }
            var hook=new Late();
            hook.previous=RENDERER.setRenderCallback(hook);
        }catch(ReflectiveOperationException|RuntimeException ex){fail(ex);}
    }

    private static void finale(QueuedModelStandard q)throws IllegalAccessException{
        if(!stock(DISC+"7610"))return;
        var texture=cached(END,1536,576);
        if(texture==null)return;
        if(endQuad==null){
            endQuad=new QuadBuilder("TheEnd script").bpp(Bpp.BITS_24).translucency(Translucency.B_PLUS_F)
                .monochrome(1).uv(0,0).pos(-188,18,160).posSize(192,72).uvSize(1,1).build();
            endQuad.persistent=true;
        }
        mesh.set(q,endQuad);
        q.vertices(0,4).texture(texture);
    }
    private static void finish()throws ReflectiveOperationException{
        var stack=(Deque<?>)screens.get(menuStack);
        var state=currentEngineState_8004dd04;
        Object last=null;
        if(state instanceof SMap map && map.submap instanceof RetailSubmap sub && sub.cut==673){
            var effect=end.get(sub);
            if(effect!=null)last=lettering.get(effect);
        }
        if(last==null)release(END);
        if(stack.isEmpty()){
            release(RELIEF);
            if(last==null)return;
        }
        Texture credits=null;
        for(var screen:stack){
            if(screen instanceof CreditsScreen sc)credits=(Texture)relief.get(sc);
        }
        if(credits==null)release(RELIEF);
        var checks=box.get(null);
        var queue=((RenderBatch)batch.get(RENDERER)).orthoPool;
        for(int i=0;i<queue.size();i++){
            if(!(queue.get(i) instanceof QueuedModelStandard q))continue;
            var obj=mesh.get(q);
            if(obj==null)continue;
            var source=((Texture[])tex.get(q))[0];
            if(obj==last && source==null)finale(q);
            else if(credits!=null && source==credits && source.width==384 && source.height==424
                    && "Credits background".equals(source.name) && stock(DISC+"5718/0")&&stock(DISC+"5718/1")){
                var replacement=cached(RELIEF,3840,4240);
                if(replacement!=null)q.texture(replacement);
            }else if(obj==checks && source!=null && source==getUiTexture()
                    && source.width==32 && source.height==16 && stock("gfx/ui/ui.png")){
                var texture=cached(UI,512,256);
                if(texture!=null)q.texture(texture).useTextureAlpha().translucency(Translucency.HALF_B_PLUS_HALF_F);
            }
        }
    }
}

