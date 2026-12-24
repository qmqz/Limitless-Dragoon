package seraphim.trails;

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

import java.io.IOException;
import java.lang.reflect.*;
import java.nio.FloatBuffer;
import java.nio.file.*;
import java.util.*;

import static legend.core.GameEngine.*;
import static legend.game.EngineStates.currentEngineState_8004dd04;
import static legend.game.scripting.ScriptLifecycleEvent.Lifecycle.*;
import static legend.game.tmd.TmdObjLoader.VERTEX_SIZE;

/**
 * Scoped extension of the original MagicFX material handling. The two mods
 * can be loaded in either order. A paper-cut/ice draw can arrive as a native
 * queue entry or as the previous MagicFX copy. Never alter the source mesh.
 */
@Mod(id="trail_fx",version="^3.0.0")
public final class TrailFX {
    private static final Logger LOG=LogManager.getLogger(TrailFX.class);
    private Field main, entries, object, custom, start, count;
    private RenderBatch batch;
    private boolean disabled;
    private String family;
    private int first2,first3, owner=-1;
    private final IdentityHashMap<QueuedModel<?,?>,Filtered> copies=new IdentityHashMap<>();
    private final Set<String> announced=new HashSet<>();
    private Variant<ShaderOptionsBattleTmd> battle;
    private Variant<ShaderOptionsStandard> standard;
    private Transfer tmdCopy, spriteCopy;

    private static Field field(Class<?> cls,String name) throws ReflectiveOperationException {
        var f=cls.getDeclaredField(name); f.setAccessible(true); return f;
    }

    public TrailFX() {
        try {
            main=field(RenderEngine.class,"mainBatch");
            entries=field(QueuePool.class,"queue");
            object=field(QueuedModel.class,"obj");
            custom=field(QueuedModel.class,"texturesUsed");
            start=field(QueuedModel.class,"startVertex");
            count=field(QueuedModel.class,"vertexCount");
            tmdCopy=new Transfer(QueuedModelBattleTmd.class);
            spriteCopy=new Transfer(QueuedModelStandard.class);
            EVENTS.register(this);
        } catch(ReflectiveOperationException | RuntimeException ex) {
            LOG.warn("TrailFX unavailable on this engine build",ex);
        }
    }

    @EventListener public void frame(RenderEvent event) {
        if(!(currentEngineState_8004dd04 instanceof Battle)) {
            if(batch!=null){copies.clear();batch=null;owner=-1;}
        }
    }

    @EventListener public void effect(ScriptLifecycleEvent e) {
        if(disabled || !(currentEngineState_8004dd04 instanceof Battle))return;
        try {
            if(e.getLifecycle()==PRE_RENDER_CALLBACK) {
                owner=-1;
                var state=SCRIPTS.getState(e.scriptIndex);
                if(state==null || !(state.innerStruct_00 instanceof EffectManagerData6c<?> m))return;
                var fx=m.effect_44;
                if(!(fx instanceof BillboardSpriteEffect0c || fx instanceof SpriteWithTrailEffect30
                    || fx instanceof LmbAnimationEffect5c
                    || fx instanceof DeffTmdRenderer14 || fx instanceof ModelEffect13c))return;
                // Copies of the stage or battle actors have no DEFF part.
                // Dragon summons are handled by their own texture replacement.
                if(fx instanceof ModelEffect13c model && (model.tmdType_04==null ||
                    switch(model.tmdType_04.flags_00){
                        case 0x02022e00,0x02026a00,0x0201ef00,0x02021900,
                             0x0202a400,0x0201ee00,0x02024200 -> true;
                        default -> false;
                    }))return;
                batch=(RenderBatch)main.get(RENDERER);
                family=fx instanceof LmbAnimationEffect5c?"LMB":fx instanceof SpriteWithTrailEffect30?"Trail":
                    fx instanceof BillboardSpriteEffect0c?"Billboard":"DEFF";
                owner=e.scriptIndex;
                first2=batch.orthoPool.size();
                first3=batch.modelPool.size();
            } else if(e.getLifecycle()==POST_RENDER_CALLBACK && e.scriptIndex==owner) {
                owner=-1;
                filter(batch.orthoPool,first2);filter(batch.modelPool,first3);
            }
        } catch(ReflectiveOperationException | IOException | RuntimeException error) {
            disabled=true;LOG.warn("TrailFX reverted to standard materials",error);
        }
    }

    @SuppressWarnings("unchecked")
    private void filter(QueuePool<QueuedModel<?,?>> pool,int first) throws ReflectiveOperationException,IOException {
        if(first>=pool.size())return;
        var list=(List<QueuedModel<?,?>>)entries.get(pool);
        for(int i=first;i<list.size();i++) {
            var q=list.get(i);
            if(custom.getBoolean(q) || !(object.get(q) instanceof MeshObj obj) || !obj.hasTexture())continue;
            boolean tmd=q instanceof QueuedModelBattleTmd;
            boolean lmb="LMB particles".equals(obj.name);
            // Only chain from the known state-copy implementation. Leave other
            // custom materials (including the boss and particle mods) alone.
            Class<?> nativeType=tmd?QueuedModelBattleTmd.class:QueuedModelStandard.class;
            if(q.getClass()!=nativeType && !(q.getClass().getSuperclass()==nativeType &&
                q.getClass().getName().equals("seraphim.magics.MagicFX$"+(tmd?"Model":"Sprite"))))continue;
            if(q.hasTranslucency() && q.shouldRender(Translucency.HALF_B_PLUS_HALF_F))continue;
            if(tmd) {
                if(!(obj.name.startsWith("DEFF index ") || obj.name.startsWith("HUD DEFF file ")
                    ||obj.name.startsWith("BattleModel Script ")))continue;
                // Its local vortex taper is a separate material in MagicFX.
                if("DEFF index 2 (flags 03032700) obj 0".equals(obj.name))continue;
            } else if(!lmb&&!"Sprite".equals(obj.name))continue;
            var copy=copies.get(q);
            if(copy==null) {
                if(tmd) {
                    if(battle==null)battle=new Variant<>(RenderEngine.BATTLE_TMD_SHADER,true);
                    copy=new Model(batch,battle,tmdCopy.light(q));
                } else {
                    if(standard==null)standard=new Variant<>(RenderEngine.STANDARD_SHADER,false);
                    copy=new Sprite(batch,standard,spriteCopy.light(q));
                }
                copies.put(q,copy);
            }
            var boxes=copy.boxes();
            if(!boxes.read(obj,start.getInt(q),count.getInt(q),tmd||lmb))continue;
            // Frozen Jet's two overlay grids each end at full brightness.
            // Verify both retail DEFF IDs, topology and UV windows.
            boxes.ice=0;
            if(tmd&&obj.meshes.length==1){
                int n=obj.meshes[0].vertices().length/VERTEX_SIZE;
                var r=boxes.areas[0];
                if(n==256&&boxes.size==1&&obj.name.equals("DEFF index 9 (flags 03036300) obj 0")&&r.equals(192,128,254,190))boxes.ice=8000;
                if(n==272&&boxes.size==2&&obj.name.equals("DEFF index 10 (flags 03036303) obj 0")){
                    // The final plane carries a second four-quad material.
                    var s=boxes.areas[1];
                    if(r.equals(64,192,126,254)&&s.equals(0,192,63,255) ||
                       s.equals(64,192,126,254)&&r.equals(0,192,63,255))boxes.ice=8015;
                }
            }
            var replacement=(QueuedModel<?,?>)copy;
            (tmd?tmdCopy:spriteCopy).apply(q,replacement);
            list.set(i,replacement);
            String label=boxes.ice>0?"Frozen Jet "+boxes.ice:family+(tmd?" TMD":lmb?" poly":" projected");
            if(announced.add(label))LOG.info("TrailFX active on {} ({})",label,obj.name);
        }
    }

    // Copy only render state, including the exact drawing sequence, depth and
    // scissors. Leave the original pool entry available for its normal reuse.
    private static final class Transfer {
        private final List<Field> fields=new ArrayList<>();
        private final Field light;
        Transfer(Class<?> type) throws ReflectiveOperationException {
            light=field(type,"lightingBuffer");
            for(var c:List.of(QueuedModel.class,type))for(var f:c.getDeclaredFields()) {
                if(Modifier.isStatic(f.getModifiers())||switch(f.getName()){
                    case "lightingBuffer","batch","shader","shaderOptions","textures","tempColour" -> true;
                    default -> false;
                })continue;
                f.setAccessible(true);fields.add(f);
            }
        }
        FloatBuffer light(Object q) throws ReflectiveOperationException{return (FloatBuffer)light.get(q);}
        void apply(Object from,Object to) throws ReflectiveOperationException {
            for(Field f:fields) {
                if(!Modifier.isFinal(f.getModifiers())){f.set(to,f.get(from));continue;}
                Object src=f.get(from), dst=f.get(to);
                switch(dst) {
                    case Matrix4f a -> a.set((Matrix4f)src);
                    case Matrix3f a -> a.set((Matrix3f)src);
                    case Vector4f a -> a.set((Vector4f)src);
                    case Vector3f a -> a.set((Vector3f)src);
                    case Vector2f a -> a.set((Vector2f)src);
                    case Rect4i a -> a.set((Rect4i)src);
                    default -> throw new IllegalStateException("Unsupported field "+f);
                }
            }
        }
    }

    private interface Filtered { Areas boxes(); }

    private static class Sprite extends QueuedModelStandard implements Filtered {
        final Variant<ShaderOptionsStandard> variant;
        final Areas boxes=new Areas();
        Sprite(RenderBatch batch,Variant<ShaderOptionsStandard> variant,FloatBuffer lights) {
            super(batch,variant.shader,variant.options,lights);this.variant=variant;
        }
        public Areas boxes(){return boxes;}
        @Override public void useShader(int index,int discard) {
            super.useShader(index,discard);boxes.bind(variant);
        }
    }

    private static class Model extends QueuedModelBattleTmd implements Filtered {
        final Variant<ShaderOptionsBattleTmd> variant;
        final Areas boxes=new Areas();
        Model(RenderBatch batch,Variant<ShaderOptionsBattleTmd> variant,FloatBuffer lights) {
            super(batch,variant.shader,variant.options,lights);this.variant=variant;
        }
        public Areas boxes(){return boxes;}
        @Override public void useShader(int index,int discard) {
            super.useShader(index,discard);boxes.bind(variant);
        }
    }

    // TMD models can have multiple materials. Separate each page / palette.
    // For LMB only the six vertices in the current draw belong to this sprite.
    private static final int LIMIT=8;
    private static final class Areas {
        final int[] keys=new int[LIMIT];
        final Vector4f[] areas=new Vector4f[LIMIT];
        int size, ice;
        Areas(){Arrays.setAll(areas,i->new Vector4f());}
        boolean read(MeshObj o,int start,int count,boolean inclusive) {
            if(count==0)start=0; // Recycled draws ignore stale first vertex on a full draw.
            size=0;
            for(Mesh m:o.meshes) {
                if(!m.textured())continue;
                var v=m.vertices();
                int stop=count==0?v.length:(start+count)*VERTEX_SIZE;
                if(stop>v.length || start<0 || stop%VERTEX_SIZE!=0)return false;
                for(int i=start*VERTEX_SIZE;i<stop;i+=VERTEX_SIZE) {
                    int tpage=(int)v[i+9], clut=(int)v[i+10];
                    if((tpage&256)!=0 || ((int)v[i+15]&2)==0)continue;
                    int key=(tpage&159)*32768+clut;
                    int j=0;while(j<size && keys[j]!=key)j++;
                    if(j==size) {
                        if(size==LIMIT)return false;
                        keys[size++]=key;
                        areas[j].set(1024,1024,-1,-1);
                    }
                    float u=v[i+7],t=v[i+8];
                    var r=areas[j];
                    r.x=java.lang.Math.min(r.x,u);r.y=java.lang.Math.min(r.y,t);
                    r.z=java.lang.Math.max(r.z,u);r.w=java.lang.Math.max(r.w,t);
                }
            }
            for(int i=0;i<size;i++) {
                var r=areas[i];
                if(!inclusive){r.z--;r.w--;}
                if(r.x<0 || r.y<0 || r.z<=r.x || r.w<=r.y || r.z>255 || r.w>255)return false;
            }
            return size>0;
        }
        void bind(Variant<?> v) {
            v.length.set(size);
            if(v.ice!=null)v.ice.set(ice);
            for(int i=0;i<size;i++) {
                v.ids[i].set(keys[i]); v.bounds[i].set(areas[i]);
            }
        }
    }

    private static final class Variant<T extends ShaderOptionsBase> {
        final Shader<T> shader;
        final T options;
        final ShaderUniformInt length, ice;
        final ShaderUniformInt[] ids=new ShaderUniformInt[LIMIT];
        final ShaderUniformVec4[] bounds=new ShaderUniformVec4[LIMIT];
        Variant(ShaderType<T> type,boolean model) throws IOException {
            Path base=Path.of("gfx","shaders");
            String name=model?"battle_tmd":"standard";
            String source=Files.readString(base.resolve(name+".fsh"));
            String anchor="if(vertBpp == 0 || vertBpp == 1) {";
            if(!source.contains(anchor) || !source.contains("void main() {"))throw new IOException("Unknown shader layout");
            source=source.replace("void main() {",SAMPLE+"void main() {")
              .replace(anchor,"if(vertBpp <= 1 && (!translucent || translucencyMode >= 2) && sampleTrail(translucent,texColour)) { } else "+anchor);
            Path vertex=base.resolve(name+".vsh");
            Path temp=Files.createTempFile("trail-",".fsh"), geom=null, vert=null;
            try {
                if(model){
                    String vs=Files.readString(vertex), gs=Files.readString(base.resolve("tmd.gsh"));
                    String varying="flat vec2 vertClut;", adjusted="smooth vec2 trailXZ; flat vec2 vertClut;";
                    if(!vs.contains(varying)||!gs.contains(varying)||!source.contains(varying)
                       ||!vs.contains("vs_out.vertUv = inUv;")||!gs.contains("gs_out.vertUv = vs_out[i].vertUv;")
                       ||!source.contains("outColour.rgb *= recolour;"))throw new IOException("Unknown TMD shader layout");
                    vert=Files.createTempFile("trail-",".vsh");
                    geom=Files.createTempFile("trail-",".gsh");
                    Files.writeString(vert,vs.replace(varying,adjusted)
                        .replace("vs_out.vertUv = inUv;","vs_out.vertUv = inUv; vs_out.trailXZ = inPos.xz;"));
                    Files.writeString(geom,gs.replace(varying,adjusted)
                        .replace("gs_out.vertUv = vs_out[i].vertUv;","gs_out.vertUv = vs_out[i].vertUv; gs_out.trailXZ = vs_out[i].trailXZ;"));
                    source=source.replace(varying,adjusted).replace("uniform int trailCount;","uniform int trailIce; uniform int trailCount;")
                        .replace("/* ICE_WRAP */","""
                            // Both ice sheets repeat a 62 texel interval over the 8x8 grid.
                            // Wrap this material alone, including the second sample across a boundary.
                            if(trailIce>0 && bounds.z-bounds.x==62.0 && bounds.w-bounds.y==62.0) {
                                ivec2 lo=ivec2(bounds.xy);
                                p=lo+((p-lo+ivec2(62))%ivec2(62));
                            }
                            """)
                        .replace("outColour.rgb *= recolour;","""
                            if(trailIce>0) {
                                vec2 dst=vec2(float(trailIce))-abs(trailXZ);
                                vec2 fade=smoothstep(vec2(0.0),vec2(2950.0),dst);
                                outColour.rgb *= fade.x*fade.y;
                            }
                            outColour.rgb *= recolour;
                            """);
                }
                Files.writeString(temp,source);
                shader=model ? RENDERER.api().makeShader("TrailFX model",vert,geom,temp,type.optionsConstructor)
                             : RENDERER.api().makeShader("TrailFX sprite",vertex,temp,type.optionsConstructor);
            } finally {
                Files.deleteIfExists(temp);
                if(vert!=null)Files.deleteIfExists(vert);
                if(geom!=null)Files.deleteIfExists(geom);
            }
            options=shader.makeOptions();
            length=shader.uniformInt("trailCount");
            ice=model?shader.uniformInt("trailIce"):null;
            for(int i=0;i<LIMIT;i++) {
                ids[i]=shader.uniformInt("trailId["+i+"]");
                bounds[i]=shader.uniformVec4("trailBox["+i+"]");
            }
        }
    }

    // Filter colours, never indices. Keep the two PSX material classes
    // separate. Occupied cutouts use a half-coverage contour and normalized
    // colour, while additive and subtractive light fades into zero energy.
    private static final String SAMPLE="""
        uniform int trailCount;
        uniform int trailId[8];
        uniform vec4 trailBox[8];

        vec4 trailTap(ivec2 p,vec4 bounds) {
            /* ICE_WRAP */
            p=clamp(p,ivec2(bounds.xy),ivec2(bounds.zw));
            ivec2 addr=ivec2(vertTpage)+ivec2((p.x+int(uvOffset.x))>>(2-vertBpp),p.y+int(uvOffset.y));
            uint packedWord=texelFetch(tex15,addr,0).r;
            uint ci=(packedWord >> ((p.x & widthMask) << indexShift)) & uint(indexMask);
            uint value=texelFetch(tex15,ivec2(vertClut)+ivec2(ci,0),0).r;
            return vec4(vec3(value&31u,(value>>5)&31u,(value>>10)&31u)/31.0,
                        value==0u?0.0:((value&32768u)!=0u?1.0:-1.0));
        }
        bool sampleTrail(bool translucent,out vec4 result) {
            if(any(notEqual(uvOffset,floor(uvOffset))))return false;
            int page=(int(vertTpage.x)>>6)+(int(vertTpage.y)>>4)+128*vertBpp;
            int key=page*32768+(int(vertClut.x)>>4)+int(vertClut.y)*64;
            int index=-1;
            for(int k=0;k<trailCount;k++) {
                if(trailId[k]==key){ index=k; break; }
                // A palette animation may have selected a different row.
                // Permit a single unambiguous UV window on the original page.
                if((trailId[k]>>15)==page && all(greaterThanEqual(vertUv,trailBox[k].xy)) &&
                    all(lessThan(vertUv,trailBox[k].zw+1.0)))index=index==-1?k:-2;
            }
            if(index<0)return false;
            vec4 bounds=trailBox[index];
            vec2 lo=vertTpage+vec2((int(bounds.x)+int(uvOffset.x))>>(2-vertBpp),bounds.y+uvOffset.y);
            vec2 hi=vertTpage+vec2((int(bounds.z)+int(uvOffset.x))>>(2-vertBpp),bounds.w+uvOffset.y);
            if(any(lessThan(lo,vec2(0))) || any(greaterThanEqual(hi,vec2(textureSize(tex15,0)))))return false;
            vec2 pos=vertUv-vec2(0.5);
            ivec2 base=ivec2(floor(pos));
            vec2 f=fract(pos);
            vec4 a=trailTap(base,bounds);
            vec4 b=trailTap(base+ivec2(1,0),bounds);
            vec4 c=trailTap(base+ivec2(0,1),bounds);
            vec4 d=trailTap(base+ivec2(1,1),bounds);
            float mn=min(min(a.a,b.a),min(c.a,d.a));
            float mx=max(max(a.a,b.a),max(c.a,d.a));
            if(mn<0.0 && mx>0.0)return false;
            result=mix(mix(a,b,f.x),mix(c,d,f.x),f.y);
            if(mn<0.0 || !translucent) {
                float coverage=abs(result.a);
                if(coverage<0.5)discard;
                result.rgb/=coverage;
                result.a=mn<0.0?0.0:1.0/31.0;
            }
            return true;
        }
        """;
}
