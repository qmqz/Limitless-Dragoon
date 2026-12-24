package seraphim.hud;

import legend.core.gpu.Bpp;
import legend.core.renderer.*;
import legend.game.Menus;
import legend.game.android.ModImage;
import legend.game.combat.Battle;
import legend.game.combat.ui.BattleHud;
import legend.game.combat.ui.BattleMenuStruct58;
import legend.game.combat.ui.ListMenu;
import legend.game.modding.coremod.CoreMod;
import legend.game.modding.events.RenderEvent;
import legend.game.textures.TextureAtlas;
import legend.game.types.BattleUiParts;
import legend.game.types.UiType;
import legend.lodmod.LodMod;
import org.joml.Vector2f;
import org.joml.Matrix4f;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;
import org.lwjgl.system.MemoryUtil;
import java.io.IOException;
import java.lang.reflect.Field;
import java.util.*;
import static legend.core.GameEngine.*;
import static legend.game.EngineStates.currentEngineState_8004dd04;
import static legend.game.Scus94491BpeSegment.battleUiParts;
import static legend.core.renderer.Translucency.*;

/** Reskin only admitted stock draws. The engine still owns all layout, UV-frame
 * decisions, opacity, clipping, gauge arithmetic, hit tests and callbacks. */
@Mod(id="battle_hud_hd",version="^3.0.0")
public final class BattleHudHD {
    private Field drawObj,start,batch,uv,stats,bar,parts,button,atlasObj,listObj,clut,transforms,elementImages,elementQuad,appliedTextures;
    private boolean inside,failed;
    private TextureAtlas registered;
    private MeshObj registeredMesh;
    private UiType reports;
    private final Map<Integer,String> atlasByVertex=new HashMap<>(), borders=new HashMap<>();
    private final Map<String,Texture> textures=new HashMap<>();
    private final Map<Integer,Obj> quads=new HashMap<>();
    private static final String[] ELEMENT={"fire","wind","light","dark","thunder","water","earth","divine"};
    private static final boolean CHECK=Boolean.getBoolean("hud.probe");

    private static Field field(Class<?> t,String name)throws ReflectiveOperationException {
        Field f=t.getDeclaredField(name);f.setAccessible(true);return f;
    }
    public BattleHudHD(){
        try{
            batch=field(RenderEngine.class,"mainBatch");
            drawObj=field(QueuedModel.class,"obj");start=field(QueuedModel.class,"startVertex");
            uv=field(QueuedModel.class,"uvOffset");clut=field(QueuedModel.class,"clutOverride");
            transforms=field(QueuedModel.class,"transforms");
            appliedTextures=field(QueuedModel.class,"textures");
            elementImages=field(BattleHud.class,"elementIcon");elementQuad=field(BattleHud.class,"elementIconQuad");
            stats=field(BattleHud.class,"nameAndPortraitObj");bar=field(BattleHud.class,"spBars");
            parts=field(BattleUiParts.class,"obj");button=field(BattleUiParts.class,"buttonVert");
            atlasObj=field(TextureAtlas.class,"obj");listObj=field(ListMenu.class,"menuObj");
            EVENTS.register(this);
        }catch(ReflectiveOperationException|RuntimeException e){fallback(e);}
    }
    private void fallback(Exception e){
        failed=true;System.err.println("BattleHudHD: retaining the stock HUD. "+e);
    }

    // The engine builds the list and victory draw queues after RenderEvent.
    // Chain existing callbacks. Re-entry means this handler is already installed.
    @EventListener public void beforeDraw(RenderEvent ignored){
        if(inside||failed||!(currentEngineState_8004dd04 instanceof Battle))return;
        class Tail implements Runnable{
            Runnable previous;
            public void run(){
                inside=true;
                try{previous.run();}finally{inside=false;}
                if(!failed&&currentEngineState_8004dd04 instanceof Battle battle)
                    try{apply(battle.hud);}catch(ReflectiveOperationException|RuntimeException e){fallback(e);}
            }
        }
        Tail callback=new Tail();
        callback.previous=RENDERER.setRenderCallback(callback);
    }

    // HDMenus can wrap registry icons. Identify the atlas draw by its source UV,
    // without mutating any atlas entry or relying on a wrapper's private vertex.
    private void atlas(String name,String replacement,int w,int h){
        var icon=registered.getIcon(LodMod.id(name));
        if(icon==null||icon.rect.w!=w||icon.rect.h!=h)return;
        var v=registeredMesh.meshes[0].vertices();
        for(int i=0;i+63<v.length;i+=64){
            if(Math.round(v[i+7]*registered.texture.width)==icon.rect.x&&
               Math.round(v[i+8]*registered.texture.height)==icon.rect.y){
                atlasByVertex.put(i/16,replacement);return;
            }
        }
    }
    private void index()throws IllegalAccessException{
        var current=getTextureAtlas();
        if(current!=registered){
            registered=current;atlasByVertex.clear();registeredMesh=null;
            if(current!=null&&atlasObj.get(current) instanceof MeshObj mesh&&mesh.meshes.length==1){
                registeredMesh=mesh;
                for(String name:List.of("dart","lavitz","shana","rose","haschel","albert","meru","kongol","miranda"))atlas(name,name,48,48);
                for(int i=0;i<8;i++)for(int f=0;f<3;f++)atlas(ELEMENT[i]+"_"+f,"spirit"+i+"_"+f,16,16);
                for(int f=0;f<2;f++)atlas("divine_overlay_"+f,"divine"+f,8,16);
                if(CHECK)System.out.println("HUD mapped "+atlasByVertex.values());
            }
        }
        var report=Menus.uiFile_800bdc3c==null?null:Menus.uiFile_800bdc3c._d2d8();
        if(report!=reports){
            reports=report;borders.clear();
            if(report!=null)for(int i=0;i<3;i++){
                var metrics=report.entries_08[i].metrics_00();
                if(metrics.length!=8)continue;
                for(var m:metrics)borders.put(m.vertexStart,"frame"+(int)m.u_00+"_"+(int)m.v_01);
            }
        }
    }
    private void apply(BattleHud hud)throws IllegalAccessException{
        if(hud==null)return;
        index();
        var draws=((RenderBatch)batch.get(RENDERER)).orthoPool;
        var menu=hud.battleMenu_800c6c34;
        Object labels=stats.get(hud),sp=bar.get(hud),ui=parts.get(battleUiParts);
        Object list=hud.listMenu_800c6b60==null?null:listObj.get(hud.listMenu_800c6b60);
        int buttonStart=button.getInt(battleUiParts);
        var items=Menus.uiFile_800bdc3c==null?null:Menus.uiFile_800bdc3c.itemIcons_c6a4();
        Object elem=elementQuad.get(hud);
        for(int i=0,n=draws.size();i<n;i++){
            if(!(draws.get(i) instanceof QueuedModelStandard q))continue;
            Object mesh=drawObj.get(q);if(mesh==null)continue;
            int v=start.getInt(q);
            if(mesh==registeredMesh){
                String art=atlasByVertex.get(v);
                if(art!=null){
                    if(!art.startsWith("spirit")&&!art.startsWith("divine")&&((Matrix4f)transforms.get(q)).m00()<11)art="turn_"+art;
                    swap(q,art,1,1,art.startsWith("divine"));
                }
            }else if(mesh==elem){
                // Only replace the stock bitmap binding. Preserve the digit's
                // live opacity, registered order, element list and visibility.
                Texture original=((Texture[])appliedTextures.get(q))[0];
                var icons=(Map<?,?>)elementImages.get(hud);
                if(original!=null&&original.width==48&&original.height==48&&icons!=null){
                    for(var entry:icons.entrySet()){
                        if(entry.getValue()!=original||!(entry.getKey() instanceof org.legendofdragoon.modloader.registries.RegistryId id))continue;
                        if(id.equals(LodMod.id(id.entryId()))){
                            Texture hd=textures.computeIfAbsent("element_"+id.entryId(),this::load);
                            if(hd!=null)q.texture(hd);
                        }
                        break;
                    }
                }
            }else if(items!=null&&mesh==items.obj&&items.entries_08.length>39){
                var m=items.entries_08[39].metrics_00();
                var xf=(Matrix4f)transforms.get(q);
                if(m.length==1&&m[0].vertexStart==v&&Math.abs(xf.m00()-7.2f)<.05f&&Math.abs(xf.m11()-7.2f)<.05f)swap(q,"skull",1,1,false);
            }else if(mesh==labels){
                if(v%12==8)swap(q,label("stats"),16,32,false);else swap(q,"slash",8,8,false);
            }else if(mesh==sp){
                swap(q,"sp",1,1,false);
            }else if(mesh==menu.menuObj){
                command(q,menu,v);
            }else if(mesh==hud.battleIconQuad && hud.battleIconsTexture.width==64&&hud.battleIconsTexture.height==64){
                var o=(Vector2f)uv.get(q);int row=Math.round(o.y*4),col=Math.round(o.x*4);
                if(row==0&&col>=0&&col<3)swap(q,"change"+col,1,1,false);
                else if(row==1&&col==0)swap(q,"revert",1,1,false);
            }else if(mesh==list){
                if(v<32)swap(q,"point"+v/4,15,8,true);
                else if(v==32)swap(q,label("mp"),24,16,false);
                else if(v==36||v==40)swap(q,"scroll"+(v-36)/4,16,8,false);
            }else if(reports!=null&&mesh==reports.obj){
                var location=(Vector2f)clut.get(q);
                String border=borders.get(v);
                if(border!=null&&location.x==720&&location.y==497){
                    swap(q,border,1,1,false);
                    // Native half-unit rail lengths leave a subpixel black
                    // gap before each lower mitre at high output scales.
                    if(border.endsWith("_56")){
                        Matrix4f xf=(Matrix4f)transforms.get(q);
                        if(xf.m11()==185||xf.m11()==113||xf.m11()==57)xf.m11(xf.m11()+.5f);
                    }
                }
            }else if(mesh==ui&&v>=buttonStart&&v<buttonStart+41*4){
                int id=(v-buttonStart)/4;
                // AdditionFX substitutes its own object during the script callback.
                // Skip the composite count rail and neighboring unused TIM scraps.
                if(id==20||id==37)swap(q,"flare",23,24,true);
                else if(id==36)swap(q,"key36",15,7,true);
                else if(id<3||id>=33&&id<=35||id>=38){
                    var metrics=Battle.buttonPressHudMetrics_800faaa0[id];
                    swap(q,"key"+id,metrics.wOrRightU_03,metrics.hOrBottomV_04,false);
                }
            }
        }
    }
    /** HP, MP and SP are part of the artwork. */
    private static String label(String name){
        return "es".equals(CONFIG.getConfig(CoreMod.LANGUAGE_CONFIG.get()).getLanguage())?name+"_es":name;
    }
    private void command(QueuedModelStandard q,BattleMenuStruct58 m,int v)throws IllegalAccessException{
        if(v==m.actionDisabledObjOffset)swap(q,"disabled",16,16,false);
        else if(v>=m.actionIconObjOffset&&v<m.actionIconTextObjOffset){
            int id=(v-m.actionIconObjOffset)/12, state=(v-m.actionIconObjOffset)%12/4;
            if(id<9&&id!=1&&id!=7)swap(q,"cmd"+id+"_"+state,16,BattleHud.battleMenuIconHeights_800fb6bc[id][state],false);
        }else if(v>=m.actionMenuBackgroundObjOffset&&v<m.highlightObjOffset){
            int piece=(v-m.actionMenuBackgroundObjOffset)/4;
            swap(q,"plate"+piece,1,piece==0?2:1,true);
        }else if(v==m.highlightObjOffset)swap(q,"flare",24,24,true);
        else if(v>=m.targetArrowsObjOffset&&v<m.targetArrowsObjOffset+12)
            swap(q,"target"+(v-m.targetArrowsObjOffset)/4,16,24,false);
    }
    private void swap(QueuedModelStandard q,String name,int w,int h,boolean additive)throws IllegalAccessException{
        Texture tex=textures.computeIfAbsent(name,this::load);
        if(tex==null)return;
        Obj quad=quads.computeIfAbsent(w*256+h,n->{
            Obj obj=new QuadBuilder("Battle HUD HD").bpp(Bpp.BITS_24).posSize(w,h).uvSize(1,1).build();
            obj.persistent=true;return obj;
        });
        drawObj.set(q,quad);
        q.vertices(0,4).uvOffset(0,0).texture(tex);
        if(name.startsWith("cmd2_"))return;
        q.useTextureAlpha().alpha(1);
        q.translucency(additive?B_PLUS_F:HALF_B_PLUS_HALF_F);
    }
    private Texture load(String name){
        try(var source=BattleHudHD.class.getResourceAsStream(name+".png")){
            if(source==null){if(CHECK)System.out.println("HUD missing "+name);return null;}
            ModImage image=ModImage.read(source);
            int w=image.getWidth(),h=image.getHeight();
            var pixels=MemoryUtil.memAlloc(w*h*4);
            try{
                for(int c:image.getRGB(0,0,w,h,null,0,w))
                    pixels.put((byte)(c>>16)).put((byte)(c>>8)).put((byte)c).put((byte)(c>>>24));
                pixels.flip();
                Texture tex=Texture.create("BattleHudHD "+name,b->{
                    b.data(pixels,w,h);b.minFilter(true);b.magFilter(true);b.wrapS(false);b.wrapT(false);
                });
                tex.persistent=true;
                if(CHECK)System.out.println("HUD used "+name);
                return tex;
            }finally{MemoryUtil.memFree(pixels);}
        }catch(IOException e){System.err.println("BattleHudHD: unavailable "+name);return null;}
    }
}
