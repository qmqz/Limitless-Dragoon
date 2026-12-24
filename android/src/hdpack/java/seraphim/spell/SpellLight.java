package seraphim.spell;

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
import java.lang.Math;
import org.legendofdragoon.modloader.events.Priority;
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


/** Material extension for the shared retail Dragoon and item archives.
 * The TMD state transfer follows the local MagicFX mod.
 * No model, script, or shared shader is edited. */
@Mod(id="spell_light",version="^3.0.0")
public final class SpellLight {
    private static final Logger LOG=LogManager.getLogger(SpellLight.class);
    private Field main,entries,object,custom,count;
    private RenderBatch batch;
    private boolean disabled;
    private int first3, first2, owner=-1;
    private ElectricityEffect38 bolt;
    private final IdentityHashMap<QueuedModel<?,?>,Model> copies=new IdentityHashMap<>();
    private final Set<String> announced=new HashSet<>();
    private Variant battle;
    private Transfer tmdCopy;

    private static Field field(Class<?> cls,String name) throws ReflectiveOperationException {
        var f=cls.getDeclaredField(name); f.setAccessible(true); return f;
    }
    public SpellLight() {
        if(!legend.game.android.GlesCompat.geometryShaders) return;
        try {
            main=field(RenderEngine.class,"mainBatch");
            entries=field(QueuePool.class,"queue");
            object=field(QueuedModel.class,"obj");
            custom=field(QueuedModel.class,"texturesUsed");
            count=field(QueuedModel.class,"vertexCount");
            tmdCopy=new Transfer(QueuedModelBattleTmd.class);
            if(VERTEX_SIZE==16)EVENTS.register(this);
        } catch(ReflectiveOperationException|RuntimeException ex) {
            LOG.warn("Spell Light unavailable on this engine build",ex);
        }
    }
    @EventListener public void frame(RenderEvent event) {
        if(batch!=null && !(currentEngineState_8004dd04 instanceof Battle)) {
            copies.clear();batch=null;owner=-1;bolt=null;
        }
    }
    // The script's DRGN0 directory is shared by all four discs. Never take a
    // transform, arena, enemy, boss or modded script solely by its effect type.
    private static boolean player(Battle b) {
        if(b.loadedDeff_800c6938==null)return false;
        var file=b.loadedDeff_800c6938.script_14;
        if(file==null || file.name==null)return false;
        String path=file.name;
        int i=path.lastIndexOf("DRGN0.BIN");
        if(i<0 || i+14!=path.length())return false;
        int k=0;
        for(int j=i+10;j<path.length();j++){
            int d=path.charAt(j)-'0';
            if(d<0||d>9)return false;
            k=10*k+d;
        }
        return (k&1)==0 && ((k>=4140 && k<=4202) || (k>=4270 && k<=4424));
    }
    @EventListener(priority=Priority.LOWEST) public void effect(ScriptLifecycleEvent e) {
        if(disabled || !(currentEngineState_8004dd04 instanceof Battle b))return;
        try {
            if(e.getLifecycle()==PRE_RENDER_CALLBACK) {
                owner=-1;bolt=null;
                var state=SCRIPTS.getState(e.scriptIndex);
                if(state==null || !(state.innerStruct_00 instanceof EffectManagerData6c<?> m))return;
                if(m.effect_44 instanceof ElectricityEffect38 arc) {
                    if(arc.callbackIndex_20<3 || !arc.type1RendererType_18)return;
                    bolt=arc;
                }else if(!(m.effect_44 instanceof DeffTmdRenderer14))return;
                if(!player(b))return;
                batch=(RenderBatch)main.get(RENDERER);
                owner=e.scriptIndex;
                first2=batch.orthoPool.size();
                first3=batch.modelPool.size();
            } else if(e.getLifecycle()==POST_RENDER_CALLBACK && e.scriptIndex==owner) {
                owner=-1;
                if(bolt!=null)arcs(batch.orthoPool,first2,bolt.boltSegmentCount_28-1);
                else filter(batch.modelPool,first3);
            }
        } catch(ReflectiveOperationException | IOException | RuntimeException error) {
            disabled=true;LOG.warn("Spell Light leaving remaining materials unchanged",error);
        }
    }
    private void report(String tag,String name) {
        if(announced.add(tag))LOG.info("Spell Light active on {} ({})",tag,name);
    }
    @SuppressWarnings("unchecked")
    private void filter(QueuePool<QueuedModel<?,?>> pool,int first) throws ReflectiveOperationException,IOException {
        if(!legend.game.android.GlesCompat.geometryShaders || first>=pool.size())return;
        var list=(List<QueuedModel<?,?>>)entries.get(pool);
        for(int i=first;i<list.size();i++) {
            var q=list.get(i);
            if(q.getClass()!=QueuedModelBattleTmd.class || custom.getBoolean(q) || !q.hasTranslucency() ||
               !(object.get(q) instanceof MeshObj obj) || !obj.name.startsWith("DEFF index "))continue;
            if(obj.hasTexture() || !q.shouldRender(Translucency.B_PLUS_F)
                || count.getInt(q)!=0 || !gradient(obj))continue;
            var copy=copies.get(q);
            if(copy==null) {
                if(battle==null)battle=new Variant();
                copy=new Model(batch,battle,tmdCopy.light(q));
                copies.put(q,copy);
            }
            tmdCopy.apply(q,copy);
            list.set(i,copy);
            report("light gradient",obj.name);
        }
    }
    private static boolean gradient(MeshObj obj) {
        if(obj.meshes.length!=1)return false;
        float[] v=obj.meshes[0].vertices();
        if(v.length<3*VERTEX_SIZE)return false;
        int dark=0,bright=0;
        for(int j=0;j<v.length;j+=VERTEX_SIZE) {
            if(((int)v[j+15]&~16)!=13)return false; // lit, coloured, translucent
            float c=Math.max(v[j+11],Math.max(v[j+12],v[j+13]));
            if(c<=.025f)dark++;
            if(c>=.16f)bright++;
        }
        return dark*8*VERTEX_SIZE>=v.length && bright>0;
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

    private static class Model extends QueuedModelBattleTmd {
        Model(RenderBatch batch,Variant variant,FloatBuffer lights) {
            super(batch,variant.shader,variant.options,lights);
        }
    }

    private static final class Variant {
        final Shader<ShaderOptionsBattleTmd> shader;
        final ShaderOptionsBattleTmd options;
        Variant() throws IOException {
            Path base=Path.of("gfx","shaders");
            String source=Files.readString(base.resolve("battle_tmd.fsh"));
            String geom=Files.readString(base.resolve("tmd.gsh"));
            String vs=Files.readString(base.resolve("battle_tmd.vsh"));
            String vertex="gs_out.vertUv = vs_out[i].vertUv;";
            if(!source.contains("outColour = vertColour;") ||
               !vs.contains("vs_out.vertUv = inUv;") || !geom.contains(vertex) || !geom.contains("out GS_OUT {"))throw new IOException("Unknown shader layout");
            vs=vs.replace("vs_out.vertUv = inUv;","vs_out.vertUv = vec2(float(gl_VertexID),0.0);");
            String corners="flat vec3 c00; flat vec3 c10; flat vec3 c01; flat vec3 c11;";
            geom=geom.replace("out GS_OUT {","out GS_OUT {"+corners)
                .replace(vertex,vertex+QUAD);
            source=source.replace("in GS_OUT {","in GS_OUT {"+corners)
                .replace("outColour = vertColour;","outColour = vertColour;"+GLOW);
            Path v=Files.createTempFile("spell-",".vsh");
            Path g=Files.createTempFile("spell-",".gsh");
            Path f=Files.createTempFile("spell-",".fsh");
            try {
                var type=RenderEngine.BATTLE_TMD_SHADER;
                shader=RENDERER.api().makeShader("Spell Light",Files.writeString(v,vs),Files.writeString(g,geom),Files.writeString(f,source),type.optionsConstructor);
            } finally {Files.deleteIfExists(v);Files.deleteIfExists(g); Files.deleteIfExists(f);}
            options=shader.makeOptions();
        }
    }
    // TmdObjLoader emits duplicate adjacency indices (2,3,1,3,0,3)
    // and (1,0,2,0,3,0). Recover all four original corner colours on
    // either half without changing a vertex, primitive, or depth sample.
    private static final String QUAD="""
        if((vs_out[0].vertFlags & 16)!=0){
            bool a=vs_out[1].vertUv.x>vs_out[0].vertUv.x;
            gs_out.c00=a?vs_out[4].vertColour.rgb:vs_out[1].vertColour.rgb;
            gs_out.c10=a?vs_out[2].vertColour.rgb:vs_out[0].vertColour.rgb;
            gs_out.c01=a?vs_out[0].vertColour.rgb:vs_out[2].vertColour.rgb;
            gs_out.c11=a?vs_out[1].vertColour.rgb:vs_out[4].vertColour.rgb;
            vec2 st=i==0?vec2(0.0,1.0):i==2?vec2(1.0,0.0):vec2(0.0);
            gs_out.vertUv=a?st:vec2(1.0)-st;
        }else{
            gs_out.c00=vs_out[0].vertColour.rgb;
            gs_out.c10=vs_out[2].vertColour.rgb;
            gs_out.c01=vs_out[4].vertColour.rgb;
            gs_out.c11=vec3(0.0);
            gs_out.vertUv=i==0?vec2(1.0,0.0):i==2?vec2(0.0,1.0):vec2(0.0);
        }
        """;
    private static final String GLOW="""
        if(translucent && !textured){
            vec2 uv=clamp(vertUv,0.0,1.0);
            if((vertFlags & 16)!=0){
                vec2 w=mix(uv,uv*uv*(3.0-2.0*uv),0.86);
                outColour.rgb=mix(mix(c00,c10,w.x),mix(c01,c11,w.x),w.y);
            }else{
                // Cubic barycentric weights with a shared interior control.
                // Sum is one. On any edge this is the same curve as the adjacent quad.
                vec3 t=vec3(uv,max(0.0,1.0-uv.x-uv.y));
                vec3 w=mix(t,t*t*(3.0-2.0*t)+2.0*t.x*t.y*t.z,0.86);
                outColour.rgb=c00*w.x+c10*w.y+c01*w.z;
            }
            vec2 footprint=fwidth(uv);
            outColour.rgb*=clamp(1.0/max(max(footprint.x,footprint.y),1.0),0.15,1.0);
        }
        """;
    // Arc Light's type 1 cross-section follows the chord of an entire bolt.
    // Where the helix turns parallel to that chord's normal, its light can
    // collapse to a hairline. Orient the existing halo along local normals.
    // Change only the transient screen strip, retaining all samples along
    // the centre, colour ramps, caps, depth and bolt count.
    private static final int STRIDE=11*VERTEX_SIZE, SEGMENT=4*STRIDE;
    private void arcs(QueuePool<QueuedModel<?,?>> pool,int first,int run)throws ReflectiveOperationException {
        if(run<2 || run>255)return;
        for(int i=first;i<pool.size();i++) {
            if(!(object.get(pool.get(i)) instanceof MeshObj obj) || !obj.name.equals("Arc Light") ||
                obj.meshes.length!=1 || obj.hasTexture())continue;
            var mesh=obj.meshes[0];
            var v=mesh.vertices();
            if(v.length==0 || v.length%(SEGMENT*run)!=0 || mesh.translucencyMode()!=Translucency.B_PLUS_F)continue;
            for(int j=0;j<v.length;j+=SEGMENT*run)orient(v,j,run);
            mesh.update();
            report("arc "+bolt.callbackIndex_20,"Arc Light");
        }
    }
    private static void orient(float[] v,int offset,int run) {
        // Normals are shared at joins. Use one direction through each end
        // cap and ease the join towards each segment's own perpendicular.
        float[] nx=new float[run],ny=new float[run],l=new float[run];
        for(int s=0;s<run;s++) {
            int a=offset+s*SEGMENT+5*VERTEX_SIZE,b=a+3*STRIDE;
            float dx=v[b]-v[a],dy=v[b+1]-v[a+1];
            float len=(float)Math.hypot(dx,dy);
            if(!Float.isFinite(len))return;
            l[s]=len;
            if(len>.001f){nx[s]=dy/len;ny[s]=-dx/len;}
        }
        for(int s=0;s<run;s++)for(int row=0;row<4;row++) {
            int r=offset+s*SEGMENT+row*STRIDE,c=r+5*VERTEX_SIZE;
            float dx=v[c+5*VERTEX_SIZE]-v[c],dy=v[c+5*VERTEX_SIZE+1]-v[c+1];
            float width=(float)Math.hypot(dx,dy);
            if(width<.0001f)continue;
            float x=nx[s],y=ny[s],span=l[s];
            int other=row==0?s-1:row==3?s+1:-1;
            if(other>=0 && other<run) {
                span=Math.min(span,l[other]);
                x=.5f*(x+nx[other]);y=.5f*(y+ny[other]);
            }
            // Prevent a fold at sharp changes in direction or foreshortened steps.
            float amp=Math.min(1f,span*.60f/width);
            for(int col=0;col<11;col++) {
                if(col==5)continue;
                int p=r+col*VERTEX_SIZE;
                float scale=((v[p]-v[c])*dx+(v[p+1]-v[c+1])*dy)/width*amp;
                v[p]=v[c]+scale*x;
                v[p+1]=v[c+1]+scale*y;
            }
        }
    }
}
