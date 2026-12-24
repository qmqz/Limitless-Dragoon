package seraphim.particlealpha;

import legend.core.QueuePool;
import legend.core.gpu.Rect4i;
import legend.core.renderer.*;
import legend.game.combat.Battle;
import legend.game.combat.particles.*;
import org.legendofdragoon.modloader.events.Priority;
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
@Mod(id="particle_alpha",version="^3.0.0")
public final class ParticleAlpha {
    private static final Logger LOG=LogManager.getLogger(ParticleAlpha.class);
    private Field main, entries, object, custom, start, count;
    private RenderBatch batch;
    private boolean disabled;
    private int first,owner=-1;
    private ParticleEffectData98 particle;
    private final IdentityHashMap<QueuedModel<?,?>,Filtered> copies=new IdentityHashMap<>();
    private final Set<String> announced=new HashSet<>();
    private Variant<ShaderOptionsBattleTmd> battle;
    private Variant<ShaderOptionsStandard> standard;
    private Transfer tmdCopy, spriteCopy;

    private static Field field(Class<?> cls,String name) throws ReflectiveOperationException {
        var f=cls.getDeclaredField(name); f.setAccessible(true); return f;
    }

    public ParticleAlpha() {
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
            LOG.warn("ParticleAlpha unavailable on this engine build",ex);
        }
    }

    @EventListener public void frame(RenderEvent event) {
        if(!(currentEngineState_8004dd04 instanceof Battle)) {
            if(batch!=null){copies.clear();batch=null;owner=-1;particle=null;}
        }
    }

    // ParticleFX v01 acts at NORMAL priority. Its replacement textures and
    // meshes must reach the renderer unmodified, regardless of jar order.
    @EventListener(priority=Priority.LOW) public void effect(ScriptLifecycleEvent e) {
        if(disabled || !(currentEngineState_8004dd04 instanceof Battle))return;
        try {
            if(e.getLifecycle()==PRE_RENDER_CALLBACK) {
                owner=-1;
                particle=null;
                var state=SCRIPTS.getState(e.scriptIndex);
                if(state==null || !(state.innerStruct_00 instanceof EffectManagerData6c<?> m)
                    || !(m.effect_44 instanceof ParticleEffectData98 p)
                    || !(p instanceof QuadParticle || p instanceof TmdParticle))return;
                batch=(RenderBatch)main.get(RENDERER);
                owner=e.scriptIndex;
                particle=p;
                first=(p instanceof QuadParticle?batch.orthoPool:batch.modelPool).size();
            } else if(e.getLifecycle()==POST_RENDER_CALLBACK && e.scriptIndex==owner) {
                owner=-1;
                var p=particle;
                particle=null;
                boolean tmd=p instanceof TmdParticle;
                if(p.obj instanceof MeshObj obj && obj.hasTexture() && "Particle".equals(obj.name))
                    filter(tmd?batch.modelPool:batch.orthoPool,obj,tmd);
            }
        } catch(ReflectiveOperationException | IOException | RuntimeException error) {
            disabled=true;LOG.warn("ParticleAlpha reverted to the game materials",error);
        }
    }

    @SuppressWarnings("unchecked")
    private void filter(QueuePool<QueuedModel<?,?>> pool,MeshObj obj,boolean tmd) throws ReflectiveOperationException,IOException {
        if(first>=pool.size() || !tmd && obj.meshes.length!=1)return;
        var list=(List<QueuedModel<?,?>>)entries.get(pool);
        for(int i=first;i<list.size();i++) {
            var q=list.get(i);
            if(q.getClass()!=(tmd?QueuedModelBattleTmd.class:QueuedModelStandard.class)
                || custom.getBoolean(q) || object.get(q)!=obj) continue;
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
            if(!boxes.read(obj,start.getInt(q),count.getInt(q),tmd))continue;
            var replacement=(QueuedModel<?,?>)copy;
            (tmd?tmdCopy:spriteCopy).apply(q,replacement);
            if(copy instanceof Sprite sprite) {
                // The shader contributes true fractional alpha only at cutout
                // edges, or where the source CLUT requests half blending.
                sprite.translucency(Translucency.HALF_B_PLUS_HALF_F);
                sprite.mode=obj.meshes[0].translucencyMode();
            }
            list.set(i,replacement);
            String label=tmd?"TmdParticle":"QuadParticle "+(((Sprite)copy).mode==null?"opaque":((Sprite)copy).mode.name());
            if(announced.add(label))LOG.info("ParticleAlpha active on {}",label);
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

    private static final class Sprite extends QueuedModelStandard implements Filtered {
        final Variant<ShaderOptionsStandard> variant;
        final Areas boxes=new Areas();
        Translucency mode;
        int pass;
        Sprite(RenderBatch batch,Variant<ShaderOptionsStandard> variant,FloatBuffer lights) {
            super(batch,variant.shader,variant.options,lights);this.variant=variant;
        }
        public Areas boxes(){return boxes;}
        @Override public void useShader(int index,int discard) {
            super.useShader(index,discard);
            pass=discard;
            boxes.bind(variant);
            variant.mode.set(mode==null?0:1+mode.ordinal());
        }
        @Override public boolean shouldRender(Translucency t,int layer) {
            // First draw only fully covered opaque fragments. In the second
            // pass resolve fractional foreground before additive light/shadow.
            return t==Translucency.HALF_B_PLUS_HALF_F || (pass==2 && t!=null && mode==t);
        }
    }

    private static final class Model extends QueuedModelBattleTmd implements Filtered {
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

    private static final int LIMIT=8;
    private static final class Areas {
        final int[] keys=new int[LIMIT];
        final Vector4f[] areas=new Vector4f[LIMIT];
        int size;
        Areas(){Arrays.setAll(areas,i->new Vector4f());}
        boolean read(MeshObj o,int start,int count,boolean tmd) {
            if(count==0)start=0;
            size=0;
            for(Mesh m:o.meshes) {
                if(!m.textured())continue;
                var v=m.vertices();
                int stop=count==0?v.length:(start+count)*VERTEX_SIZE;
                if(stop>v.length || start<0 || stop%VERTEX_SIZE!=0 || !tmd && stop!=4*VERTEX_SIZE)return false;
                for(int i=start*VERTEX_SIZE;i<stop;i+=VERTEX_SIZE) {
                    int tpage=(int)v[i+9], clut=(int)v[i+10], bpp=(tpage>>7)&3;
                    if(((int)v[i+15]&2)==0)continue;
                    if(bpp>2)return false;
                    int key=((tpage&31)+(bpp<<5))*32768+(bpp==2?0:clut);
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
                if(!tmd){r.z--;r.w--;}
                if(r.x<0 || r.y<0 || r.z<r.x || r.w<r.y || r.z>255 || r.w>255)return false;
            }
            return size>0;
        }
        void bind(Variant<?> v) {
            if(v.mode==null) {
                v.length.set(size);
                for(int i=0;i<size;i++)v.ids[i].set(keys[i]);
            }
            for(int i=0;i<size;i++)v.bounds[i].set(areas[i]);
        }
    }

    private static final class Variant<T extends ShaderOptionsBase> {
        final Shader<T> shader;
        final T options;
        final ShaderUniformInt length,mode;
        final ShaderUniformInt[] ids=new ShaderUniformInt[LIMIT];
        final ShaderUniformVec4[] bounds=new ShaderUniformVec4[LIMIT];
        Variant(ShaderType<T> type,boolean model) throws IOException {
            Path base=Path.of("gfx","shaders");
            String name=model?"battle_tmd":"standard";
            String source=Files.readString(base.resolve(name+".fsh"));
            String anchor="if(vertBpp == 0 || vertBpp == 1) {";
            if(!source.contains(anchor) || !source.contains("void main() {"))throw new IOException("Unknown shader layout");
            source=source.replace("void main() {",TAPS+(model?TMD:SPRITE)+"void main() {")
                .replace(anchor,(model
                    ? "if(vertBpp<3 && sampleShard(texColour,translucent,translucencyMode)) {} else "
                    : "if(vertBpp<3) { outColour=resolveSprite(translucencyMode); return; } else ")+anchor);
            Path vertex=base.resolve(name+".vsh");
            Path temp=Files.createTempFile("particlealpha-",".fsh");
            try {
                Files.writeString(temp,source);
                shader=model ? RENDERER.api().makeShader("ParticleAlpha model",vertex,base.resolve("tmd.gsh"),temp,type.optionsConstructor)
                             : RENDERER.api().makeShader("ParticleAlpha sprite",vertex,temp,type.optionsConstructor);
            } finally {Files.deleteIfExists(temp);}
            options=shader.makeOptions();
            length=model?shader.uniformInt("paCount"):null;
            mode=model?null:shader.uniformInt("paMode");
            for(int i=0;i<(model?LIMIT:1);i++) {
                if(model)ids[i]=shader.uniformInt("paId["+i+"]");
                bounds[i]=shader.uniformVec4("paBox["+i+"]");
            }
        }
    }

    // Decode live VRAM only after the stock vertex shader has resolved the
    // active CLUT. Keep zero, solid and STP black as three distinct values.
    private static final String TAPS="""
        uniform vec4 paBox[8];

        vec4 particleTap(ivec2 p, vec4 bounds) {
            p=clamp(p,ivec2(bounds.xy),ivec2(bounds.zw));
            uint value;
            if(vertBpp==2) {
                value=texelFetch(tex15,ivec2(vertTpage)+p,0).r;
            } else {
                int bits=4<<vertBpp;
                uint word=texelFetch(tex15,ivec2(vertTpage)+ivec2(p.x>>(2-vertBpp),p.y),0).r;
                uint index=(word >> ((p.x & (16/bits-1))*bits)) & uint((1<<bits)-1);
                value=texelFetch(tex15,ivec2(vertClut)+ivec2(index,0),0).r;
            }
            return vec4(vec3(value&31u,(value>>5)&31u,(value>>10)&31u)/31.0,
                value==0u?0.0:((value&32768u)!=0u?1.0:-1.0));
        }
        vec4 particleGather(vec2 uv,vec4 box, out vec4 taps[4]) {
            vec2 p=uv-vec2(.5);
            ivec2 base=ivec2(floor(p));
            vec2 f=fract(p);
            taps[0]=particleTap(base,box);
            taps[1]=particleTap(base+ivec2(1,0),box);
            taps[2]=particleTap(base+ivec2(0,1),box);
            taps[3]=particleTap(base+ivec2(1,1),box);
            return vec4(1.-f.x,f.x,1.-f.x,f.x)*vec4(1.-f.y,1.-f.y,f.y,f.y);
        }
        """;

    private static final String SPRITE="""
        uniform int paMode;

        // Cardinal cubic interpolation for surface colour. For alpha use
        // non-negative weights so a distant texel cannot punch a new hole or
        // spread an additive halo across the cutout. Width tracks zoom.
        vec4 cubic(float f) {
            float f2=f*f, f3=f2*f;
            return vec4(-.5*f+f2-.5*f3, 1.-2.5*f2+1.5*f3,
                        .5*f+2.*f2-1.5*f3, -.5*f2+.5*f3);
        }
        void putTap(vec4 t, float w, inout vec4 solid, inout vec4 light) {
            if(t.a==0.)return;
            vec4 c=vec4(t.rgb,1.)*w;
            if(paMode==0 || t.a<0.)solid+=c;
            else light+=c;
        }
        vec4 resolveSprite(int drawMode) {
            vec4 t[4];
            vec4 w=particleGather(vertUv+uvOffset,paBox[0],t);
            vec4 solid=vec4(0.), light=vec4(0.);
            vec2 span=fwidth(vertUv);
            float pixel=max(span.x,span.y);
            for(int j=0;j<4;j++)putTap(t[j],w[j],solid,light);
            float width=clamp(pixel*.7,.20,.50);
            float full=solid.a+light.a;
            float coverage=smoothstep(.5-width,.5+width,full);
            if(coverage<.00001)discard;
            float opaque=coverage*smoothstep(.5-width,.5+width,solid.a/full);
            float stp=coverage-opaque;
            if(discardTranslucency==1. && opaque<.99999)discard;
            if(discardTranslucency==2. && drawMode==1 &&
                (opaque>=.99999 || (opaque<.00001 && paMode!=1)))discard;
            if(drawMode!=1 && stp<.00001)discard;
            if(pixel<.70) {
                vec2 p=vertUv+uvOffset-vec2(.5);
                ivec2 base=ivec2(floor(p));
                vec4 wx=cubic(fract(p.x)),wy=cubic(fract(p.y));
                vec4 a=vec4(0.),b=vec4(0.);
                for(int y=0;y<4;y++)for(int x=0;x<4;x++) {
                    vec4 tap=(x==1 || x==2) && (y==1 || y==2)
                        ? t[(y-1)*2+x-1]
                        : particleTap(base+ivec2(x-1,y-1),paBox[0]);
                    putTap(tap,wx[x]*wy[y],a,b);
                }
                if(a.a>.15)solid=a;
                if(b.a>.15)light=b;
            }
            vec3 colour=clamp(solid.rgb*vertColour.rgb/max(solid.a,.00001),0.,1.);
            vec3 energy=clamp(light.rgb*vertColour.rgb/max(light.a,.00001),0.,1.);
            // The engine scales quarter intensity when it selects that pass.
            // Opaque texels in a quarter-intensity primitive need it here too.
            if(paMode==4)colour*=.25;
            if(discardTranslucency==1.)return vec4(colour*recolour,1.);
            if(drawMode==1) {
                float halfLight=paMode==1?.5*stp:0.;
                float alpha=opaque+halfLight;
                return vec4((colour*opaque+energy*halfLight)*recolour/alpha,alpha);
            }
            return vec4(energy*stp*recolour,1.);
        }
        """;

    private static final String TMD="""
        uniform int paCount;
        uniform int paId[8];
        vec4 facetSample(vec2 p,vec4 bounds,float type,bool translucent,int mode) {
            vec4 t[4];
            vec4 w=particleGather(p,bounds,t);
            vec4 sum=vec4(0.);
            for(int j=0;j<4;j++) {
                if(t[j].a==type || (!translucent && t[j].a!=0.)
                    || (translucent && mode>1 && type>0. && t[j].a==0.)) {
                    sum+=vec4(t[j].rgb,1.)*w[j];
                }
            }
            return sum;
        }
        bool sampleShard(out vec4 colour,bool translucent,int mode) {
            if(any(notEqual(uvOffset,vec2(0))))return false;
            int page=(int(vertTpage.x)>>6)+(int(vertTpage.y)>>4);
            int key=(page+(vertBpp<<5))*32768;
            if(vertBpp!=2)key+=(int(vertClut.x)>>4)+int(vertClut.y)*64;
            int i=0;
            for(;i<paCount;i++)if(paId[i]==key)break;
            if(i==paCount)return false;
            vec4 box=paBox[i];
            vec2 dx=dFdx(vertUv),dy=dFdy(vertUv);
            float size=max(length(dx),length(dy));
            // The centre texel selects the original depth/STP pass, even
            // when the facet is narrower than a screen pixel.
            vec4 centre=particleTap(ivec2(floor(vertUv)),box);
            float type=centre.a;
            if(type==0.) {colour=vec4(0.);return true;}
            vec4 sum;
            if(size<=1.) {
                sum=facetSample(vertUv,box,type,translucent,mode);
            } else {
                // Within a projected pixel take four rotated sample points.
                // The spread starts at zero under 1:1 magnification. Limit
                // long axes on near edge-on triangles to their local region.
                float strength=smoothstep(1.,2.,size)*.125;
                dx*=strength*min(1.,8./max(.001,length(dx)));
                dy*=strength*min(1.,8./max(.001,length(dy)));
                vec2 u=dx*3.+dy, v=dy*3.-dx;
                sum=facetSample(vertUv+u,box,type,translucent,mode)
                    +facetSample(vertUv-u,box,type,translucent,mode)
                    +facetSample(vertUv+v,box,type,translucent,mode)
                    +facetSample(vertUv-v,box,type,translucent,mode);
            }
            colour=vec4(sum.a>.00001?sum.rgb/sum.a:centre.rgb,max(type,0.));
            return true;
        }
        """;
}
