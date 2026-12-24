package seraphim.bossfx;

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

/** Reconstruct untextured DEFF light fields inside the original polygons.
 * Indexed by exact package, part and flags. A position and colour check
 * guards against reusing a profile on a variant or an animated mesh. */
@Mod(id="boss_fx",version="^3.0.0")
public final class BossFX {
    private static final Logger LOG=LogManager.getLogger(BossFX.class);
    private Field main, entries, object, custom, count;
    private RenderBatch batch;
    private boolean disabled;
    private int first, owner=-1;
    private final IdentityHashMap<QueuedModel<?,?>,Pass> copies=new IdentityHashMap<>();
    private final Map<String,Profile> profiles=new HashMap<>();
    private final Set<String> announced=new HashSet<>();
    private Transfer transfer;
    private Gradient gradient;
    private String active;
    private Object lastScript;

    private static Field field(Class<?> cls,String name) throws ReflectiveOperationException {
        var f=cls.getDeclaredField(name); f.setAccessible(true); return f;
    }
    public BossFX(){
        try(var input=new Scanner(BossFX.class.getResourceAsStream("/boss_fx/Profiles.csv"))){
            while(input.hasNextLine()){
                String[] cols=input.nextLine().split(",");
                String[] parts=cols[0].split("[.]");
                String key=parts[0]+"/DEFF index "+parts[1]+" (flags "+cols[1]+") obj 0";
                profiles.put(key,new Profile(cols));
            }
            main=field(RenderEngine.class,"mainBatch");
            entries=field(QueuePool.class,"queue");
            object=field(QueuedModel.class,"obj");
            custom=field(QueuedModel.class,"texturesUsed");
            count=field(QueuedModel.class,"vertexCount");
            transfer=new Transfer(QueuedModelBattleTmd.class);
            EVENTS.register(this);
        }catch(ReflectiveOperationException|RuntimeException error){
            LOG.warn("BossFX could not initialize",error);
        }
    }
    @EventListener public void frame(RenderEvent e){
        if(!(currentEngineState_8004dd04 instanceof Battle) && batch!=null){
            copies.clear();lastScript=null;active=null;batch=null;owner=-1;
        }
    }
    @EventListener public void effect(ScriptLifecycleEvent e){
        if(disabled || !(currentEngineState_8004dd04 instanceof Battle b))return;
        try{
            if(e.getLifecycle()==PRE_RENDER_CALLBACK){
                owner=-1;
                var s=SCRIPTS.getState(e.scriptIndex);
                if(s==null || !(s.innerStruct_00 instanceof EffectManagerData6c<?> m)
                    || !(m.effect_44 instanceof DeffTmdRenderer14 d) || d.tmd_08==null)return;
                var deff=b.loadedDeff_800c6938;
                if(deff==null || deff.script_14==null || deff.managerState_18==null)return;
                if(lastScript!=deff.script_14){
                    lastScript=deff.script_14;
                    var path=Path.of(deff.script_14.name);
                    active=path.getParent()!=null && path.getParent().endsWith("DRGN0.BIN")?path.getFileName()+"/":null;
                }
                if(active==null || !profiles.containsKey(active+d.tmd_08.name))return;
                batch=(RenderBatch)main.get(RENDERER);
                owner=e.scriptIndex;
                first=batch.modelPool.size();
            }else if(e.getLifecycle()==POST_RENDER_CALLBACK && owner==e.scriptIndex){
                owner=-1;
                filter(batch.modelPool);
            }
        }catch(ReflectiveOperationException|RuntimeException|IOException error){
            disabled=true;LOG.warn("BossFX restored native materials",error);
        }
    }
    @SuppressWarnings("unchecked")
    private void filter(QueuePool<QueuedModel<?,?>> pool) throws ReflectiveOperationException,IOException{
        if(first>=pool.size())return;
        var list=(List<QueuedModel<?,?>>)entries.get(pool);
        for(int i=first;i<list.size();i++){
            var q=list.get(i);
            if(q.getClass()!=QueuedModelBattleTmd.class || custom.getBoolean(q) || count.getInt(q)!=0
                || !(q.shouldRender(Translucency.B_PLUS_F)||q.shouldRender(Translucency.B_MINUS_F))
                || !(object.get(q) instanceof MeshObj obj) || obj.hasTexture() || obj.meshes.length!=1)continue;
            String key=active+obj.name;
            var profile=profiles.get(key);
            if(profile==null || !profile.matches(obj.meshes[0].vertices()))continue;
            if(gradient==null)gradient=new Gradient();
            var pass=copies.get(q);
            if(pass==null){
                pass=new Pass(batch,gradient,transfer.light(q));copies.put(q,pass);
            }
            transfer.apply(q,pass);
            pass.profile=profile;
            list.set(i,pass);
            if(announced.add(key))LOG.info("BossFX active on {}",key);
        }
    }
    private static final class Profile{
        final Vector4f centre;
        final Vector4f[] rings;
        final int length,signature;
        Profile(String[] row){
            length=Integer.parseInt(row[2])*VERTEX_SIZE;
            signature=Integer.parseUnsignedInt(row[3],16);
            int n=(row.length-7)/2;
            centre=new Vector4f(Float.parseFloat(row[4]),Float.parseFloat(row[5]),Float.parseFloat(row[6]),n);
            rings=new Vector4f[n];
            for(int i=0;i<n;i++){
                int rgb=Integer.parseInt(row[8+2*i],16);
                rings[i]=new Vector4f((rgb>>16)/255f,(rgb>>8&255)/255f,(rgb&255)/255f,Float.parseFloat(row[7+2*i]));
            }
        }
        boolean matches(float[] v){
            if(v.length!=length)return false;
            int hash=1;
            for(int j=0;j<v.length;j+=VERTEX_SIZE){
                for(int i=0;i<3;i++)hash=hash*31+(int)v[j+i];
                for(int i=11;i<14;i++)hash=hash*31+java.lang.Math.round(v[j+i]*255f);
            }
            return hash==signature;
        }
    }
    private static final class Pass extends QueuedModelBattleTmd{
        final Gradient gradient;
        Profile profile;
        Pass(RenderBatch b,Gradient g,FloatBuffer lights){
            super(b,g.shader,g.options,lights);gradient=g;
        }
        @Override public void useShader(int index,int discard){
            super.useShader(index,discard);
            gradient.centre.set(profile.centre);
            for(int j=0;j<profile.rings.length;j++)gradient.stops[j].set(profile.rings[j]);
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

    private static final class Gradient{
        final Shader<ShaderOptionsBattleTmd> shader;
        final ShaderOptionsBattleTmd options;
        final ShaderUniformVec4 centre;
        final ShaderUniformVec4[] stops=new ShaderUniformVec4[5];
        Gradient() throws IOException{
            Path base=Path.of("gfx","shaders");
            String vs=Files.readString(base.resolve("battle_tmd.vsh"));
            String fs=Files.readString(base.resolve("battle_tmd.fsh"));
            String inject="vs_out.vertUv = inUv;";
            String colour="outColour.rgb *= recolour;";
            if(!vs.contains(inject)||!fs.contains(colour)||!fs.contains("void main() {"))throw new IOException("Unsupported shader");
            vs=vs.replace("void main() {","uniform vec4 bossCentre; void main() {").replace(inject,"""
                // Only untextured, additive or subtractive DEFF materials use this variant.
                // Carry local coordinates in the unused UV and alpha channels.
                vec3 local=inPos.xyz-bossCentre.xyz;
                vs_out.vertUv=local.xy;
                vs_out.vertColour.a=local.z;
                if(bossCentre.w>0.0){
                    vs_out.vertColour.rgb=clamp(l.lightColour * clamp(l.lightDirection * vec4(inNorm,1.0),0.0,8.0).rgb + l.backgroundColour.rgb,0.0,8.0);
                }
                """);
            fs=fs.replace("void main() {",SOURCE+"void main() {")
                .replace(colour,"""
                    vec3 local=vec3(vertUv,vertColour.a);
                    if(bossCentre.w>0.0){
                        outColour.rgb=fieldColour(length(local),vertColour.rgb);
                    }else{
                        // Greham's spun spear. The wedge reaches radius 475
                        // and its leading edge lies along the local -Z axis.
                        float radius=length(local.xz);
                        float tip=1.0-smoothstep(370.0,472.0,radius);
                        float edge=smoothstep(0.0,22.0,max(local.x,0.0));
                        float tail=1.0-smoothstep(0.76,1.17,atan(max(local.x,0.0),max(-local.z,0.001)));
                        outColour.rgb*=tip*edge*tail;
                    }
                    """+colour);
            Path v=Files.createTempFile("boss-fx-",".vsh"), f=null;
            try{
                f=Files.createTempFile("boss-fx-",".fsh");
                Files.writeString(v,vs);Files.writeString(f,fs);
                shader=RENDERER.api().makeShader("BossFX",v,base.resolve("tmd.gsh"),f,RenderEngine.BATTLE_TMD_SHADER.optionsConstructor);
            }finally{Files.deleteIfExists(v);if(f!=null)Files.deleteIfExists(f);}
            options=shader.makeOptions();
            centre=shader.uniformVec4("bossCentre");
            for(int j=0;j<stops.length;j++)stops[j]=shader.uniformVec4("bossStop["+j+"]");
        }
    }

    // Remove the polygon spokes by interpolating the retail colour stops
    // in object-space radius. Limit slopes independently in each channel,
    // including the black outer boundary. Preserve the original clamped
    // lighting at each stop and the native blend mode.
    private static final String SOURCE="""
        uniform vec4 bossCentre;
        uniform vec4 bossStop[5];
        vec3 lit(int i,vec3 light){
            return clamp(bossStop[i].rgb*light,0.0,1.0);
        }
        vec3 slope(vec3 a,vec3 b){
            return (sign(a)+sign(b))*min(min(abs(a),abs(b)),0.25*abs(a+b));
        }
        vec3 fieldColour(float r,vec3 light){
            int last=int(bossCentre.w)-1;
            if(r<=bossStop[0].w)return lit(0,light);
            for(int i=0;i<last;i++){
                int j=i+1;
                if(r>bossStop[j].w)continue;
                float span=bossStop[j].w-bossStop[i].w;
                float t=(r-bossStop[i].w)/span;
                vec3 c0=lit(i,light),c1=lit(j,light),d=(c1-c0)/span;
                vec3 left=vec3(0.0),right=vec3(0.0);
                if(i>0)left=slope((c0-lit(i-1,light))/(bossStop[i].w-bossStop[i-1].w),d);
                if(j<last)right=slope(d,(lit(j+1,light)-c1)/(bossStop[j+1].w-bossStop[j].w));
                vec3 c=mix(c0,c1,t*t*(3.0-2.0*t))+span*t*(1.0-t)*((1.0-t)*left-t*right);
                return clamp(c,min(c0,c1),max(c0,c1));
            }
            return lit(last,light);
        }
        """;
}


