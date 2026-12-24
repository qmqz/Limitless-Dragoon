package seraphim.magics;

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
 * Retain the game's VRAM, CLUT animations, sorting and draw ranges. Only the
 * eligible material passes get private shader variants. The originals and
 * the engine's pooled draw objects are never patched or written back.
 */
@Mod(id="magic_fx",version="^3.0.0")
public final class MagicFX {
    private static final Logger LOG=LogManager.getLogger(MagicFX.class);
    private Field main, entries, object, custom, start, count;
    private RenderBatch batch;
    private boolean disabled;
    private int first2,first3, owner=-1;
    private final IdentityHashMap<QueuedModel<?,?>,Filtered> copies=new IdentityHashMap<>();
    private final Set<String> announced=new HashSet<>();
    private Variant<ShaderOptionsBattleTmd> battle;
    private Variant<ShaderOptionsStandard> standard;
    private Transfer tmdCopy, spriteCopy;

    private static Field field(Class<?> cls,String name) throws ReflectiveOperationException {
        var f=cls.getDeclaredField(name); f.setAccessible(true); return f;
    }

    public MagicFX() {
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
            LOG.warn("MagicFX unavailable on this engine build",ex);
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
                batch=(RenderBatch)main.get(RENDERER);
                owner=e.scriptIndex;
                first2=batch.orthoPool.size();
                first3=batch.modelPool.size();
            } else if(e.getLifecycle()==POST_RENDER_CALLBACK && e.scriptIndex==owner) {
                owner=-1;
                filter(batch.orthoPool,first2);filter(batch.modelPool,first3);
            }
        } catch(ReflectiveOperationException | IOException | RuntimeException error) {
            disabled=true;LOG.warn("MagicFX reverted to standard materials",error);
        }
    }

    @SuppressWarnings("unchecked")
    private void filter(QueuePool<QueuedModel<?,?>> pool,int first) throws ReflectiveOperationException,IOException {
        if(first>=pool.size())return;
        var list=(List<QueuedModel<?,?>>)entries.get(pool);
        for(int i=first;i<list.size();i++) {
            var q=list.get(i);
            if(custom.getBoolean(q) || !q.hasTranslucency() ||
               !(q.shouldRender(Translucency.B_PLUS_F)||q.shouldRender(Translucency.B_MINUS_F)
                 ||q.shouldRender(Translucency.B_PLUS_QUARTER_F)) ||
               !(object.get(q) instanceof MeshObj obj))continue;
            boolean tmd=q.getClass()==QueuedModelBattleTmd.class;
            boolean lmb="LMB particles".equals(obj.name);
            if(tmd) {
                if(!(obj.name.startsWith("DEFF index ") || obj.name.startsWith("HUD DEFF file ")
                    ||obj.name.startsWith("BattleModel Script ")))continue;
            } else if(q.getClass()!=QueuedModelStandard.class ||
                   !(lmb||"Generic sprite".equals(obj.name)||"Sprite".equals(obj.name)))continue;
            boolean beam=tmd && isBeam(obj);
            if(!obj.hasTexture()&&!beam)continue;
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
            boxes.wind=tmd && "DEFF index 2 (flags 03032700) obj 0".equals(obj.name)
                && obj.meshes.length==1 && obj.meshes[0].vertices().length==160*VERTEX_SIZE;
            if(beam)boxes.size=-1;
            else if(!boxes.read(obj,start.getInt(q),count.getInt(q),tmd||lmb))continue;
            var replacement=(QueuedModel<?,?>)copy;
            (tmd?tmdCopy:spriteCopy).apply(q,replacement);
            list.set(i,replacement);
            String label=boxes.wind?"Spinning Gale core":beam?"healing beam":tmd?"DEFF TMD":obj.name;
            if(announced.add(label))LOG.info("MagicFX active on {} ({})",label,obj.name);
        }
    }

    // The shared healing column has three sections along its height and
    // three across. The lowest row originally ended at full luminance.
    private static boolean isBeam(MeshObj obj) {
        if(!"HUD DEFF file 9 obj 0".equals(obj.name)||obj.meshes.length!=1||obj.hasTexture())return false;
        var v=obj.meshes[0].vertices();
        if(v.length!=36*VERTEX_SIZE)return false;
        for(int i=0;i<v.length;i+=VERTEX_SIZE) {
            float y=v[i+1],z=java.lang.Math.abs(v[i+2]);
            if(v[i]!=1||v[i+15]!=29||(z!=118&&z!=500)||(y!=-2&&y!=-558&&y!=-4686&&y!=-7159))return false;
        }
        return true;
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
        int size; boolean wind;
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
                    if((tpage&384)!=0 || ((int)v[i+15]&2)==0)continue;
                    int key=(tpage&31)*32768+clut;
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
            if(v.wind!=null)v.wind.set(wind?1:0);
            for(int i=0;i<size;i++) {
                v.ids[i].set(keys[i]); v.bounds[i].set(areas[i]);
            }
        }
    }

    private static final class Variant<T extends ShaderOptionsBase> {
        final Shader<T> shader;
        final T options;
        final ShaderUniformInt length, wind;
        final ShaderUniformInt[] ids=new ShaderUniformInt[LIMIT];
        final ShaderUniformVec4[] bounds=new ShaderUniformVec4[LIMIT];
        Variant(ShaderType<T> type,boolean model) throws IOException {
            Path base=Path.of("gfx","shaders");
            String name=model?"battle_tmd":"standard";
            String source=Files.readString(base.resolve(name+".fsh"));
            String anchor="if(vertBpp == 0 || vertBpp == 1) {";
            if(!source.contains(anchor) || !source.contains("void main() {"))throw new IOException("Unknown shader layout");
            source=source.replace("void main() {",SAMPLE+"void main() {")
              .replace(anchor,"if(vertBpp == 0 && translucent && translucencyMode >= 2 && sampleMagic(texColour)) { } else "+anchor);
            Path vertex=base.resolve(name+".vsh");
            Path temporaryVertex=null;
            if(model) {
                String original=Files.readString(vertex);
                if(!original.contains("vs_out.vertUv = inUv;"))throw new IOException("Unknown vertex shader layout");
                String vs=original.replace("void main() {","uniform int magicCount; uniform int magicWind; void main() {")
                    .replace("vs_out.vertUv = inUv;",
                        """
                        vs_out.vertUv = magicCount < 0 ? vec2(inPos.z/500.0, (-inPos.y-2.0)/510.0) : inUv;
                        if(magicWind != 0) {
                            // Axis of the original six offset rings in DRGN0/4322/0/2.
                            float y=inPos.y;
                            vec2 centre = y < -4000.0 ? vec2(-193.125,247.125)
                                        : y < -3000.0 ? vec2(-36.75,91.0)
                                        : y < -2000.0 ? vec2(174.0,-104.25)
                                        : y < -1200.0 ? vec2(-13.0,-132.625)
                                        : y < -200.0 ? vec2(-116.125,34.625)
                                        : vec2(-29.0,0.0);
                            vec2 dir=inPos.xz-centre;
                            mat4 mv=camera*t.model;
                            vec3 axis=mv[1].xyz;
                            vec3 n=mat3(mv)*vec3(dir.x,0.0,dir.y);
                            vec3 eye=(mv*pos).xyz;
                            eye-=axis*(dot(axis,eye)/max(dot(axis,axis),1e-8));
                            float cosine=abs(dot(eye,n))*inversesqrt(max(dot(eye,eye)*dot(n,n),1e-8));
                            vs_out.vertColour.rgb*=mix(0.025,1.0,smoothstep(0.30,0.81,cosine));
                        }
                        """);
                source=source.replace("outColour.rgb *= recolour;","""
                    if(magicCount < 0) {
                        float falloff = 1.0 - 0.76 * smoothstep(0.0, 1.0, abs(vertUv.x));
                        outColour.rgb *= falloff * smoothstep(0.0, 1.0, vertUv.y);
                    }
                    outColour.rgb *= recolour;
                    """);
                temporaryVertex=Files.createTempFile("magic-",".vsh");
                vertex=Files.writeString(temporaryVertex,vs);
            }
            Path temp=Files.createTempFile("magic-",".fsh");
            try {
                Files.writeString(temp,source);

                shader=model ? RENDERER.api().makeShader("MagicFX model",vertex,base.resolve("tmd.gsh"),temp,type.optionsConstructor)
                             : RENDERER.api().makeShader("MagicFX sprite",vertex,temp,type.optionsConstructor);
            } finally {Files.deleteIfExists(temp); if(temporaryVertex!=null)Files.deleteIfExists(temporaryVertex);}
            options=shader.makeOptions();
            length=shader.uniformInt("magicCount");
            wind=model?shader.uniformInt("magicWind"):null;
            for(int i=0;i<LIMIT;i++) {
                ids[i]=shader.uniformInt("magicId["+i+"]");
                bounds[i]=shader.uniformVec4("magicBox["+i+"]");
            }
        }
    }

    // Filter colours after CLUT lookup. Zero texels contribute no light. Preserve
    // native hard coverage and both render passes if any nonzero tap is opaque.
    private static final String SAMPLE="""
        uniform int magicCount;
        uniform int magicId[8];
        uniform vec4 magicBox[8];

        vec4 magicTap(ivec2 p,vec4 bounds) {
            p=clamp(p,ivec2(bounds.xy),ivec2(bounds.zw));
            uint index=texelFetch(tex15,ivec2(vertTpage)+ivec2(p.x>>2,p.y),0).r;
            uint ci=(index >> ((p.x&3)*4)) & 15u;
            uint value=texelFetch(tex15,ivec2(vertClut)+ivec2(ci,0),0).r;
            return vec4(vec3(value&31u,(value>>5)&31u,(value>>10)&31u)/31.0,
                        value==0u?0.0:((value&32768u)!=0u?1.0:-1.0));
        }
        bool sampleMagic(out vec4 result) {
            if(any(notEqual(uvOffset,vec2(0.0))))return false;
            int page=(int(vertTpage.x)>>6)+(int(vertTpage.y)>>4);
            int key=page*32768+(int(vertClut.x)>>4)+int(vertClut.y)*64;
            int i=0;
            for(;i<magicCount;i++)if(magicId[i]==key)break;
            if(i>=magicCount)return false;
            vec2 pos=vertUv-vec2(0.5);
            ivec2 base=ivec2(floor(pos));
            vec2 f=fract(pos);
            vec4 bounds=magicBox[i];
            vec4 a=magicTap(base,bounds);
            vec4 b=magicTap(base+ivec2(1,0),bounds);
            vec4 c=magicTap(base+ivec2(0,1),bounds);
            vec4 d=magicTap(base+ivec2(1,1),bounds);
            if(min(min(a.a,b.a),min(c.a,d.a))<0.0)return false;
            result=mix(mix(a,b,f.x),mix(c,d,f.x),f.y);
            return true;
        }
        """;
}



