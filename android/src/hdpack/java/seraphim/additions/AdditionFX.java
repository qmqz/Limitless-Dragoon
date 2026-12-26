package seraphim.additions;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import legend.core.QueuePool;
import legend.core.gpu.Bpp;
import legend.core.renderer.*;
import legend.game.combat.Battle;
import legend.game.combat.types.DragoonAdditionScriptData1c;
import legend.game.combat.types.PerfectDragoonAdditionEffect30;
import legend.game.modding.events.RenderEvent;
import legend.game.combat.effects.*;
import legend.game.scripting.ScriptLifecycleEvent;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;
import org.lwjgl.system.MemoryUtil;
import static legend.core.GameEngine.*;
import static legend.game.EngineStates.currentEngineState_8004dd04;
import static legend.core.renderer.Translucency.*;

/** Only revisit draws submitted by the retail addition callbacks. No script, timing,
 *  input, camera, random, collision, effect state or global UI changes. */
@Mod(id="addition_fx",version="^3.0.0")
public final class AdditionFX {
    private static final org.apache.logging.log4j.Logger LOG=org.apache.logging.log4j.LogManager.getLogger(AdditionFX.class);
    private QueuePool<QueuedModel<?,?>> pool;
    private Field obj,transforms,colour,clut,start,alpha;
    private int script=-1,first;
    private Object effect;
    private boolean disabled;

    private static Field field(Class<?> type,String name) throws ReflectiveOperationException {
        var f=type.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    public AdditionFX(){
        try{
            pool=((RenderBatch)field(RenderEngine.class,"mainBatch").get(RENDERER)).orthoPool;
            obj=field(QueuedModel.class,"obj");
            transforms=field(QueuedModel.class,"transforms");
            colour=field(QueuedModel.class,"colour");
            clut=field(QueuedModel.class,"clutOverride");
            start=field(QueuedModel.class,"startVertex");
            alpha=field(QueuedModelStandard.class,"alpha");
            EVENTS.register(this);
        }catch(ReflectiveOperationException|RuntimeException ex){
            LOG.warn("AdditionFX could not bind this renderer. Retaining retail effects.",ex);
        }
    }

    @EventListener public void callback(ScriptLifecycleEvent ev){
        if(disabled || !(currentEngineState_8004dd04 instanceof Battle))return;
        switch(ev.getLifecycle()){
            case PRE_TICK_CALLBACK,PRE_RENDER_CALLBACK -> {
                script=-1;
                var state=SCRIPTS.getState(ev.scriptIndex);
                if(state==null)return;
                var data=state.innerStruct_00;
                if(ev.getLifecycle()==ScriptLifecycleEvent.Lifecycle.PRE_TICK_CALLBACK){
                    if(!(data instanceof SpTextEffect40 || data instanceof AdditionNameTextEffect1c || data instanceof PerfectDragoonAdditionEffect30))return;
                    effect=data;
                }else if(data instanceof DragoonAdditionScriptData1c){
                    effect=data;
                }else{
                    if(!(data instanceof EffectManagerData6c<?> manager))return;
                    var fx=manager.effect_44;
                    if(!(fx instanceof AdditionSparksEffect08 || fx instanceof AdditionOverlaysEffect44))return;
                    effect=fx;
                }
                first=pool.size();
                script=ev.scriptIndex;
            }
            case POST_TICK_CALLBACK,POST_RENDER_CALLBACK -> {
                if(script!=ev.scriptIndex)return;
                script=-1;
                try{ refine(first,pool.size()); }
                catch(ReflectiveOperationException|RuntimeException ex){
                    disabled=true;
                    LOG.warn("AdditionFX retained the game's remaining effects",ex);
                }finally{effect=null;}
            }
            default -> {}
        }
    }

    // Floating numbers are drawn directly by BattleHud before script processing.
    // Only the retail digit meshes in the current frame are eligible.
    @EventListener public void battleHud(RenderEvent event){
        if(disabled || !(currentEngineState_8004dd04 instanceof Battle battle) || !battle.hud.isFloatingNumberOnScreen())return;
        try{
            for(int i=0;i<pool.size();i++){
                if(!(pool.get(i) instanceof QueuedModelStandard q) || !(obj.get(q) instanceof MeshObj mesh))continue;
                if(mesh.name.startsWith("Type 3 Floating Digit ") || mesh.name.startsWith("Type 1 Floating Digit ") || mesh.name.equals("Miss Floating Digit")){
                    glyph(q,mesh,true);
                }
            }
        }catch(ReflectiveOperationException|RuntimeException ex){
            disabled=true;
            LOG.warn("AdditionFX retained the original battle HUD",ex);
        }
    }

    private Obj spark;
    private Texture stroke;
    private Obj reticleShadow;
    private Texture shadowRamp;
    private final Map<Stroke,Obj> lines=new HashMap<>();
    private final Map<Glyph,Tile> tiles=new HashMap<>();
    // Render-thread scratch for live VRAM checks. Only changed tiles retain a copy.
    private final int[] livePalette=new int[16],liveColours=new int[64*48];
    private record Rect(int w,int h,float x,float y,float z){}
    private final Map<Rect,Obj> quads=new HashMap<>();

    private void refine(int from,int to)throws ReflectiveOperationException{
        for(int i=from;i<to;i++){
            if(!(pool.get(i) instanceof QueuedModelStandard q))continue;
            var source=(Obj)obj.get(q);
            if(effect instanceof AdditionSparksEffect08){
                if(source.name.equals("Addition spark")){
                    if(spark==null)spark=buildSpark();
                    obj.set(q,spark);
                }
            }else if(source==RENDERER.lineBox || source==RENDERER.lineBoxBPlusF){
                if(effect instanceof AdditionOverlaysEffect44)
                    rim(q,source==RENDERER.lineBoxBPlusF);
            }else if(effect instanceof AdditionOverlaysEffect44 a && source==a.reticleBorderShadow){
                shadow(q);
            }else if(source instanceof MeshObj ui && ui.name.equals("Battle UI Parts")){
                glyph(q,ui,false);
            }
        }
    }

    // Preserve each rotating shadow's original quad, subtractive blend and fade.
    // Give the hard cut under the border a fraction of a pixel of coverage.
    private void shadow(QueuedModelStandard q)throws ReflectiveOperationException{
        if(RENDERER.getRenderHeight()<=RENDERER.getNativeHeight())return;
        if(shadowRamp==null){
            var data=MemoryUtil.memAlloc(256*4);
            try{
                for(int i=0;i<256;i++){
                    float x=(i+.5f)/256;
                    byte c=(byte)Math.round(255*x*(1-smooth(.948f,1,x)));
                    data.put(c).put(c).put(c).put((byte)255);
                }
                data.flip();
                shadowRamp=Texture.create("AdditionFX shadow coverage",b->{
                    b.data(data,256,1);b.minFilter(true);b.magFilter(true);b.wrapS(false);b.wrapT(false);
                });
                shadowRamp.persistent=true;
            }finally{MemoryUtil.memFree(data);}
            reticleShadow=new QuadBuilder("AdditionFX reticle shadow").bpp(Bpp.BITS_24)
                .pos(-1f,-.5f,0).size(1,1).uv(0,0).uvSize(1,1).translucency(B_MINUS_F).build();
            reticleShadow.persistent=true;
        }
        obj.set(q,reticleShadow);
        q.texture(shadowRamp);
    }

    // The game projects each individual segment into a unit quad, head at y=0.
    // Centre the new profile on the same half-pixel and keep both endpoints.
    private static Obj buildSpark(){
        var b=new PolyBuilder("AdditionFX spark").disableBackfaceCulling();
        float[] t={0,.034f,.10f,.24f,.54f,.82f,1};
        float[] radius={.40f,.93f,1,.86f,.68f,.47f,.18f};
        float[] light={.25f,1,1,.92f,.76f,.52f,0};
        float[] x={-1.68f,-.86f,-.49f,-.24f,0,.24f,.49f,.86f,1.68f};
        float[] shade={0,.083f,.32f,.93f,1,.93f,.32f,.083f,0};
        int[] corners={0,1,2,2,1,3};
        for(int r=0;r<t.length-1;r++)for(int c=0;c<x.length-1;c++)for(int j:corners){
            int a=r+(j>>1),d=c+(j&1);
            b.addVertex(.5f+x[d]*radius[a],t[a],0).monochrome(light[a]*shade[d]);
        }
        var o=b.build();o.persistent=true;return o;
    }

    // Screen-space line coverage with mitred corners. The centre of each edge
    // and all colour, counter, shadow, size and visibility decisions remain native.
    private record Stroke(float side,boolean additive){}
    private void rim(QueuedModelStandard q,boolean additive)throws ReflectiveOperationException{
        Matrix4f m=(Matrix4f)transforms.get(q);
        float side=(float)Math.hypot(m.m00(),m.m01());
        if(side<2 || side>2048 || RENDERER.getRenderHeight()<=RENDERER.getNativeHeight())return;
        if(stroke==null){
            var pixels=MemoryUtil.memAlloc(64*4);
            try{
                for(int x=0;x<64;x++){
                    float u=Math.abs((x+.5f)/32-1);
                    float cover=1-smooth(.33f,.91f,u);
                    pixels.put((byte)255).put((byte)255).put((byte)255).put((byte)Math.round(255*cover));
                }
                pixels.flip();
                stroke=Texture.create("AdditionFX edge",b->{b.data(pixels,64,1);b.minFilter(true);b.magFilter(true);});
                stroke.persistent=true;
            }finally{MemoryUtil.memFree(pixels);}
        }
        float normalized=Math.round(side*256)/256f;
        Stroke key=new Stroke(normalized,additive);
        var mode=additive?B_PLUS_F:HALF_B_PLUS_HALF_F;
        Obj line=lines.get(key);
        if(line==null){
            float reach=(additive?.50f:.68f)/normalized;
            var b=new PolyBuilder("AdditionFX reticle",VertexOrder.TRIANGLE_STRIP)
                .disableBackfaceCulling().bpp(Bpp.BITS_24).translucency(mode);
            for(int i=0;i<=4;i++){
                int x=(i==1||i==2)?1:-1,y=(i==2||i==3)?1:-1;
                b.addVertex(x*(.5f-reach),y*(.5f-reach),0).uv(.0078125f,.5f);
                b.addVertex(x*(.5f+reach),y*(.5f+reach),0).uv(.9921875f,.5f);
            }
            line=b.build();
            if(lines.size()<160){line.persistent=true;lines.put(key,line);}
            else line.delete();
        }
        obj.set(q,line);
        q.translucency(mode).texture(stroke).alpha(1).useTextureAlpha();
    }
    private static float smooth(float a,float b,float x){
        float t=Math.clamp((x-a)/(b-a),0f,1f);
        return t*t*(3-2*t);
    }
    // Read the actual sprite rectangle and live palette. Never resample beyond a
    // single 4bpp tile, even for the backwards UVs on the button press indicator.
    private record Glyph(int vertex,int x,int y){}
    private static final class Tile{
        final int[] colours;
        final Texture texture;
        final int[] palette;
        int checked;
        Tile(int[] colours,int[] palette,Texture texture){this.palette=palette;this.colours=colours;this.texture=texture;}
    }
    private void glyph(QueuedModelStandard q,MeshObj ui,boolean digit)throws ReflectiveOperationException{
        if(ui.meshes.length!=1)return;
        int vertex=digit?0:start.getInt(q);
        float[] v=ui.meshes[0].vertices();
        int a=vertex*16;
        if(a<0 || a+63>=v.length)return;
        int u=(int)v[a+7],r=(int)v[a+8],du=(int)v[a+55]-u,dv=(int)v[a+56]-r;
        int w=Math.abs(du),h=Math.abs(dv);
        if(w==0 || h==0 || w>64 || h>48 || v[a+48]-v[a]!=w || v[a+49]-v[a+1]!=h)return;
        // The Divine iris crosses a logical page boundary. standard.fsh fetches
        // the neighbouring VRAM words without wrapping U back to the page start.
        boolean iris=effect instanceof DragoonAdditionScriptData1c dial && dial.charId_18==9 &&
            u==232 && r==120 && du==31 && dv==31;
        if(Math.min(u,u+du)<0 || Math.min(r,r+dv)<0 || Math.max(u,u+du)>(iris?263:256) || Math.max(r,r+dv)>256)return;
        var p=(Vector2f)clut.get(q);
        int px=(int)p.x,py=(int)p.y;
        if(digit){
            int packed=(int)v[a+10];
            px=(packed&63)*16;py=packed>>>6;
            if(px!=896 || py!=312 || v.length!=64)return;
        }else if(!(px>=704 && px<=752 && py>=496 && py<=511) && !(px==912 && py>=304 && py<=319))return;
        int packed=(px==912?0x50+py-304:((px-704)+py-496));
        if(iris && packed!=0xc)return;
        boolean frame=effect instanceof DragoonAdditionScriptData1c && (packed==0x32 || packed>=0x50 && packed<=0x57);
        boolean centre=effect instanceof DragoonAdditionScriptData1c && packed==0x34;
        boolean solid=frame || digit || centre;
        Glyph key=new Glyph(digit?-(u+256*r)-1:vertex,px,py);
        Tile t=tiles.get(key);
        int tick=legend.game.Scus94491BpeSegment_800b.tickCount_800bb0fc;
        if(t==null || t.checked!=tick){
            t=tile(t,key,u,r,du,dv,w,h,px,py,solid,frame,digit);
            if(t==null)return;
            t.checked=tick;
        }
        var rect=quads.computeIfAbsent(new Rect(w,h,v[a],v[a+1],v[a+2]),dims->{
            var value=new QuadBuilder("AdditionFX glyph").bpp(Bpp.BITS_24).pos(dims.x,dims.y,dims.z).size(w,h)
                .uv(0,0).uvSize(1,1).translucency(B_PLUS_F).build();
            value.persistent=true;
            return value;
        });
        obj.set(q,rect);
        q.vertices(0,4).texture(t.texture);
        // The frame and pointer have opaque CLUT entries. Keep them in the
        // depth-writing pass, behind the travelling star and additive eye flash.
        if(frame){
            // Preserve the opaque depth pass for the body. STP covers only
            // fractional contour samples, using the native half-blend pass.
            q.translucency(HALF_B_PLUS_HALF_F);
        }else if(centre){
            q.alpha(.5f).useTextureAlpha();
        }else if(digit){
            float opacity=alpha.getFloat(q);
            q.translucency(HALF_B_PLUS_HALF_F).alpha(opacity<0?1:opacity).useTextureAlpha();
        }
        if(digit || effect instanceof DragoonAdditionScriptData1c)return;
        Vector3f c=(Vector3f)colour.get(q);
        // Keep the leading glyph and the original per-tick fade. Suppress only
        // the additive duplicates which fill the counters of neighbouring letters.
        if(effect instanceof SpTextEffect40 sp){
            float head=(sp.brightness_02-(sp.brightness_02>>>3))/128f;
            if(c.x>0 && c.x<head && sp.brightness_02>=8){
                // At launch, the unfilled history contains the same origin
                // seven times. Avoid a second full-strength, stationary label.
                int slot=(sp.brightness_02-Math.round(c.x*128))/(sp.brightness_02>>>3)-1;
                float gain=.19f+.23f*c.x/head;
                if(slot>1 && slot<sp.charArray_3c.length){
                    var prior=sp.charArray_3c[slot-1];
                    var here=sp.charArray_3c[slot];
                    if(prior.x_00==here.x_00 && prior.y_04==here.y_04)gain*=.09f;
                }
                c.mul(gain);
            }
        }else if(effect instanceof AdditionNameTextEffect1c && c.x<1){
            c.mul(.12f+.19f*c.x);
        }
    }

    private Tile tile(Tile t,Glyph key,int u,int r,int du,int dv,int w,int h,int px,int py,boolean solid,boolean frame,boolean digit){
        int[] pal=livePalette;
        for(int i=0;i<16;i++)pal[i]=GPU.getPixel15(px+i,py)&65535;
        boolean changed=t==null || t.colours.length!=w*h || !java.util.Arrays.equals(pal,t.palette);
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int xx=u+(du>0?x:-x-1),yy=r+(dv>0?y:-y-1);
            int packed=GPU.getPixel15(704+(xx>>2),256+yy);
            int c=pal[(packed>>((xx&3)*4))&15];
            if(!solid && c>0 && c<32768)return null; // preserve any mixed opaque/transparent palette
            int index=y*w+x;
            liveColours[index]=c;
            if(!changed && t.colours[index]!=c)changed=true;
        }
        if(changed){
            if(t==null && tiles.size()>=320)return null;
            int[] colours=java.util.Arrays.copyOf(liveColours,w*h);
            int id=digit?0x48:px==912?0x50+py-304:px-704+py-496;
            var image=HudArt.render(u,r,du,dv,id,pal,Battle.asciiTable_800fa788);
            // Unknown tiles, including the page-crossing Divine flash (with
            // live pixels from the adjacent page), keep their exact v02 path.
            var tex=image==null?filter(colours,w,h,solid,frame,digit):upload(image,solid,frame);
            tex.persistent=true;
            if(t!=null)t.texture.delete();
            t=new Tile(colours,pal.clone(),tex);
            tiles.put(key,t);
        }
        return t;
    }
    private static Texture upload(legend.game.android.Awt.BufferedImage image,boolean solid,boolean frame){
        int w=image.getWidth(),h=image.getHeight();
        var data=MemoryUtil.memAlloc(w*h*4);
        try{
            HudArt.rgba(image,data,solid,frame);
            data.flip();
            return Texture.create("AdditionFX outlined HUD",b->{
                b.data(data,w,h);
                b.minFilter(!frame);b.magFilter(!frame);
                b.wrapS(false);b.wrapT(false);
            });
        }finally{MemoryUtil.memFree(data);}
    }

    private static float cubic(float a,float b,float c,float d,float t){
        return b+.5f*t*((c-a)+t*(2*a-5*b+4*c-d+t*(3*(b-c)+d-a)));
    }

    private static float ch(int[] src,int w,int h,int x,int y,int bits){
        x=Math.clamp(x,0,w-1); y=Math.clamp(y,0,h-1);
        if(bits==15)return src[y*w+x]==0?0:1;
        return ((src[y*w+x]>>bits)&31)/31f;
    }

    private static Texture filter(int[] src,int w,int h,boolean solid,boolean frame,boolean digit){
        final int s=6;
        var data=MemoryUtil.memAlloc(w*h*s*s*4);
        try{
            float[] row=new float[4],rgb=new float[4];
            for(int y=0;y<h*s;y++)for(int x=0;x<w*s;x++){
                float u=(x+.5f)/s-.5f,v=(y+.5f)/s-.5f;
                int ix=(int)Math.floor(u),iy=(int)Math.floor(v);
                for(int bits=0;bits<=(solid?15:10);bits+=5){
                    for(int k=0;k<4;k++){
                        int j=iy+k-1;
                        row[k]=cubic(ch(src,w,h,ix-1,j,bits),ch(src,w,h,ix,j,bits),
                            ch(src,w,h,ix+1,j,bits),ch(src,w,h,ix+2,j,bits),u-ix);
                    }
                    float value=cubic(row[0],row[1],row[2],row[3],v-iy);
                    rgb[bits/5]=Math.clamp(value,0f,1f);
                }
                // These are additive sprites. Restore edge contrast after resampling
                // without shifting the original palette or the arrow/glow falloff.
                float peak=Math.max(rgb[0],Math.max(rgb[1],rgb[2]));
                float gain=1;
                if((h==16 && (w==8 || w==32) || h==12 && w==12) && peak>0 && !solid){
                    float ink=.16f*peak+.84f*smooth(.26f,.87f,peak);
                    gain=ink/peak;
                }
                float coverage=solid?rgb[3]:1;
                if(solid){
                    gain=coverage>0.005f?1/coverage:0;
                    coverage=smooth(.06f,.94f,coverage);
                    if(digit && peak>0){
                        float ink=Math.clamp(peak*gain,0f,1f);
                        gain=(.16f*ink+.84f*smooth(.28f,.84f,ink))/peak;
                    }
                    if(frame){
                        // The standard shader treats RGBA zero as transparent,
                        // RGB with clear STP as depth-writing, set STP as half.
                        if(coverage<.22f)gain=0;
                        coverage=coverage>=.22f && coverage<.78f ? 1 : 0;
                    }
                }
                for(int k=0;k<3;k++)data.put((byte)Math.round(255*Math.clamp(rgb[k]*gain,0f,1f)));
                data.put((byte)Math.round(255*coverage));
            }
            data.flip();
            return Texture.create("AdditionFX retail HUD tile",b->{
                b.data(data,w*s,h*s);
                b.minFilter(!frame);b.magFilter(!frame);
                b.wrapS(false);b.wrapT(false);
            });
        }finally{MemoryUtil.memFree(data);}
    }
}
