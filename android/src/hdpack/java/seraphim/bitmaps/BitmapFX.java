package seraphim.bitmaps;

import legend.core.QueuePool;
import legend.core.gpu.Rect4i;
import legend.core.renderer.*;
import legend.game.combat.Battle;
import legend.game.combat.effects.*;
import legend.game.modding.events.RenderEvent;
import legend.game.scripting.ScriptLifecycleEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.*;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;
import org.legendofdragoon.modloader.events.Priority;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static legend.core.GameEngine.*;
import static legend.game.EngineStates.currentEngineState_8004dd04;
import static legend.game.scripting.ScriptLifecycleEvent.Lifecycle.*;
import static legend.game.tmd.TmdObjLoader.VERTEX_SIZE;

/**
 * Contour reconstruction for small DEFF cells and Archangel's winged soldiers.
 * The retail script still selects every sprite, palette, trail and draw time.
 */
@Mod(id="bitmap_fx",version="^3.0.0")
public final class BitmapFX {
    private static final Logger LOG=LogManager.getLogger(BitmapFX.class);
    private final IdentityHashMap<QueuedModelStandard,Frame> frames=new IdentityHashMap<>();
    private final List<Field> fields=new ArrayList<>();
    private final Set<String> announced=new HashSet<>();
    private Field main,queue,object,custom,count,light;
    private RenderBatch batch;
    private int first,owner=-1,billboardFlags;
    private boolean disabled,trail;
    private Material material;

    private static Field field(Class<?> type,String name) throws ReflectiveOperationException {
        Field f=type.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }
    public BitmapFX() {
        try {
            main=field(RenderEngine.class,"mainBatch");
            queue=field(QueuePool.class,"queue");
            object=field(QueuedModel.class,"obj");
            custom=field(QueuedModel.class,"texturesUsed");
            count=field(QueuedModel.class,"vertexCount");
            light=field(QueuedModelStandard.class,"lightingBuffer");
            // The existing MagicFX transfer convention preserves draw sequence,
            // clipping, colour, lighting and depth without modifying a pool entry.
            for(var type:List.of(QueuedModel.class,QueuedModelStandard.class))
                for(Field f:type.getDeclaredFields()) {
                    if(Modifier.isStatic(f.getModifiers())||switch(f.getName()) {
                        case "batch","shader","shaderOptions","lightingBuffer","textures","tempColour" -> true;
                        default -> false;
                    })continue;
                    f.setAccessible(true);fields.add(f);
                }
            EVENTS.register(this);
        } catch(ReflectiveOperationException|RuntimeException ex) {
            LOG.warn("BitmapFX unavailable on this engine build",ex);
        }
    }

    @EventListener public void reset(RenderEvent e) {
        if(batch!=null && !(currentEngineState_8004dd04 instanceof Battle)) {
            frames.clear();batch=null;owner=-1;
        }
    }

    @EventListener(priority=Priority.LOW)
    public void effect(ScriptLifecycleEvent e) {
        var stage=e.getLifecycle();
        if(disabled || (stage!=PRE_RENDER_CALLBACK && stage!=POST_RENDER_CALLBACK)
            || !(currentEngineState_8004dd04 instanceof Battle))return;
        try {
            if(stage==PRE_RENDER_CALLBACK) {
                owner=-1;
                var s=SCRIPTS.getState(e.scriptIndex);
                if(s==null || !(s.innerStruct_00 instanceof EffectManagerData6c<?> m))return;
                var fx=m.effect_44;
                trail=fx instanceof SpriteWithTrailEffect30;
                var sprite=fx instanceof BillboardSpriteEffect0c b?b:
                    fx instanceof SpriteWithTrailEffect30 t && t.subEffect_1c instanceof BillboardSpriteEffect0c b?b:null;
                // Shared HUD sprites and projected 3D surfaces have separate owners.
                if(sprite==null || (sprite.flags_00&0xfff00)==0xfff00 || (m.params_10.flags_00&0x4000000)!=0)return;
                billboardFlags=trail?0:sprite.flags_00;
                batch=(RenderBatch)main.get(RENDERER);
                first=batch.orthoPool.size();
                owner=e.scriptIndex;
            } else if(owner==e.scriptIndex) {
                owner=-1;
                if(batch.orthoPool.size()>first)apply();
            }
        } catch(ReflectiveOperationException|IOException|RuntimeException ex) {
            disabled=true;
            LOG.warn("BitmapFX retaining previous materials after incompatible data",ex);
        }
    }

    static boolean acceptsCell(int flags,float x,float y,float w,float h,float tpage,float clut) {
        if(w<4 || h<1 || x<0 || x+w>256 || y<0 || y+h>256)return false;
        if(w<=64 && h<=64)return true;
        // DRGN0/5396/0/11 selects TIM 5395/23. GenericSpriteEffect24 packs
        // the page and CLUT separately from the page-local UV rectangle.
        return flags==0x04029400 && x==0 && y==32 && w==248 && h==80
            && tpage==768/64 && clut==((486<<6) | (1008>>4));
    }

    @SuppressWarnings("unchecked")
    private void apply() throws ReflectiveOperationException,IOException {
        var entries=(List<QueuedModel<?,?>>)queue.get(batch.orthoPool);
        for(int i=first;i<entries.size();i++) {
            if(!(entries.get(i) instanceof QueuedModelStandard q))continue;
            boolean magic=q.getClass().getName().equals("seraphim.magics.MagicFX$Sprite");
            if((!magic && q.getClass()!=QueuedModelStandard.class) || custom.getBoolean(q) || count.getInt(q)!=0
                || !(object.get(q) instanceof MeshObj o) || !"Generic sprite".equals(o.name)
                || o.meshes.length!=1 || !o.meshes[0].textured())continue;
            var v=o.meshes[0].vertices();
            if(v.length!=4*VERTEX_SIZE || ((int)v[9]&0x180)!=0)continue;
            float x=v[7],y=v[8],w=v[2*VERTEX_SIZE+7]-x,h=v[VERTEX_SIZE+8]-y;
            if(!acceptsCell(billboardFlags,x,y,w,h,v[9],v[10]))continue;
            var next=frames.get(q);
            if(next==null) {
                if(material==null)material=new Material();
                next=new Frame(batch,material,(FloatBuffer)light.get(q));
                frames.put(q,next);
            }
            for(Field f:fields) {
                if(!Modifier.isFinal(f.getModifiers())){f.set(next,f.get(q));continue;}
                Object src=f.get(q);
                switch(f.get(next)) {
                    case Matrix4f a -> a.set((Matrix4f)src);
                    case Matrix3f a -> a.set((Matrix3f)src);
                    case Vector4f a -> a.set((Vector4f)src);
                    case Vector3f a -> a.set((Vector3f)src);
                    case Vector2f a -> a.set((Vector2f)src);
                    case Rect4i a -> a.set((Rect4i)src);
                    default -> throw new IllegalStateException("Unknown draw field "+f);
                }
            }
            next.bounds.set(x,y,x+w-1,y+h-1);
            entries.set(i,next);
            String tag=(trail?"trail":w>64?"Archangel billboard":"billboard")+(magic?" over MagicFX":" on stock");
            if(announced.add(tag))LOG.info("BitmapFX active for {} ({} x {})",tag,(int)w,(int)h);
        }
    }

    private static final class Frame extends QueuedModelStandard {
        final Material material;
        final Vector4f bounds=new Vector4f();
        Frame(RenderBatch batch,Material m,FloatBuffer light) {
            super(batch,m.shader,m.options,light);
            material=m;
        }
        @Override public void useShader(int index,int discard) {
            super.useShader(index,discard);
            material.bounds.set(bounds);
        }
    }

    static String fragmentSource() throws IOException {
        Path base=Path.of("gfx","shaders");
        String fs=Files.readString(base.resolve("standard.fsh"));
        String anchor="if(vertBpp == 0 || vertBpp == 1) {";
        if(!fs.contains(anchor)||!fs.contains("void main() {"))throw new IOException("Unrecognized standard shader");
        return fs.replace("void main() {",GLSL+"void main() {").replace(anchor,
            "if(vertBpp == 0 && all(equal(uvOffset,vec2(0.0))) && useTextureAlpha==0 && sampleFrame(texColour,translucencyMode)) { } else "+anchor);
    }

    private static final class Material {
        final Shader<ShaderOptionsStandard> shader;
        final ShaderOptionsStandard options;
        final ShaderUniformVec4 bounds;
        Material() throws IOException {
            Path base=Path.of("gfx","shaders");
            String fs=fragmentSource();
            Path tmp=Files.createTempFile("bitmap-fx-",".fsh");
            try {
                Files.writeString(tmp,fs);
                shader=RENDERER.api().makeShader("BitmapFX",base.resolve("standard.vsh"),tmp,RenderEngine.STANDARD_SHADER.optionsConstructor);
            } finally {Files.deleteIfExists(tmp);}
            options=shader.makeOptions();
            bounds=shader.uniformVec4("frameBounds");
        }
    }

    private static final String GLSL="""
        uniform vec4 frameBounds;
        // Sign encodes the PSX material class. Never average palette indices.
        vec4 bitmapTexel(ivec2 p) {
            p=clamp(p,ivec2(frameBounds.xy),ivec2(frameBounds.zw));
            uint word=texelFetch(tex15,ivec2(vertTpage)+ivec2(p.x>>2,p.y),0).r;
            uint i=(word>>((p.x&3)*4))&15u;
            uint c=texelFetch(tex15,ivec2(vertClut)+ivec2(i,0),0).r;
            return vec4(vec3(c&31u,(c>>5)&31u,(c>>10)&31u)/31.0,
                        c==0u ? 0.0 : ((c&32768u)==0u ? -1.0 : 1.0));
        }

        // Twelve samples centred on the four nearest texels. The structure
        // tensor below narrows the footprint across contours, retaining tiny
        // streaks and embers even when the billboard rotates or changes scale.
        const ivec2 taps[12]=ivec2[12](
                          ivec2(0,-1),ivec2(1,-1),
            ivec2(-1,0),  ivec2(0,0), ivec2(1,0),  ivec2(2,0),
            ivec2(-1,1),  ivec2(0,1), ivec2(1,1),  ivec2(2,1),
                          ivec2(0,2), ivec2(1,2));
        vec3 axisMoment(vec2 g) {
            return vec3(g.x*g.x-g.y*g.y,2.0*g.x*g.y,dot(g,g));
        }
        bool sampleFrame(out vec4 result,int mode) {
            vec2 uv=vertUv-vec2(0.5);
            vec2 f=fract(uv);
            ivec2 at=ivec2(floor(uv));
            vec4 c[12];
            float l[12];
            float high=-1.0,low=1.0;
            for(int i=0;i<12;++i) {
                c[i]=bitmapTexel(at+taps[i]);
                high=max(high,c[i].a); low=min(low,c[i].a);
                l[i]=dot(c[i].rgb,vec3(0.25,0.5,0.25));
            }
            if(high==0.0 && low==0.0){result=vec4(0);return true;}
            // A mixed STP boundary must keep the correct depth and blend pass.
            if(high>0.0 && low<0.0)return false;
            bool mask=(mode<=1 || low<0.0);
            vec3 t=mix(mix(axisMoment(vec2(l[4]-l[2],l[7]-l[0])),
                           axisMoment(vec2(l[5]-l[3],l[8]-l[1])),f.x),
                       mix(axisMoment(vec2(l[8]-l[6],l[10]-l[3])),
                           axisMoment(vec2(l[9]-l[7],l[11]-l[4])),f.x),f.y);
            vec2 edge=0.23*t.xy/(t.z+0.01);
            vec3 sum=vec3(0.0);
            float total=0.0,covered=0.0;
            for(int i=0;i<12;++i) {
                vec2 d=vec2(taps[i])-f;
                float r2=dot(d,d)+dot(edge,vec2(d.x*d.x-d.y*d.y,2.0*d.x*d.y));
                // Compact cardinal kernel with a zero at one source texel.
                float k=max(0.0,1.0-0.4*r2);
                float w=k*k*(1.5625*k*k-0.5625);
                sum+=w*c[i].rgb;
                total+=w;
                covered+=w*abs(c[i].a);
            }
            // Additive and subtractive falloffs carry colour into clear black.
            // Cutouts and half-blends keep a single, normalized foreground.
            if(mask && covered<0.5*total) {result=vec4(0);return true;}
            vec3 lo=min(min(c[3].rgb,c[4].rgb),min(c[7].rgb,c[8].rgb));
            vec3 hi=max(max(c[3].rgb,c[4].rgb),max(c[7].rgb,c[8].rgb));
            vec3 rgb=clamp(sum/max(mask?covered:total,1e-5),lo,hi);
            result=vec4(rgb,high>0.0 && (!mask || covered>0.0) ? 1.0/31.0 : 0.0);
            return true;
        }
        """;
}
