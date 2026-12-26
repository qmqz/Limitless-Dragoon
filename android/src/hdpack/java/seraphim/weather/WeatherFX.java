package seraphim.weather;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.*;
import java.util.zip.CRC32;
import legend.core.GameEngine;
import legend.core.gpu.Bpp;
import legend.core.renderer.*;
import legend.game.modding.events.RenderEvent;
import legend.game.submap.*;
import legend.game.unpacker.Loader;
import org.apache.logging.log4j.LogManager;
import org.joml.Matrix4f;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;
import org.lwjgl.system.MemoryUtil;
import static legend.core.GameEngine.*;
import static legend.game.EngineStates.currentEngineState_8004dd04;
import static legend.game.tmd.TmdObjLoader.VERTEX_SIZE;

/** Late binding for field snow, prints, skids and the Law Pod. No replacement of the
 * actor, script, particle list, shadow CLUT or the earlier AtmosphereFX layers. */
@Mod(id="weather_fx",version="^3.0.0")
public final class WeatherFX {
    private static final org.apache.logging.log4j.Logger LOG=LogManager.getLogger(WeatherFX.class);
    private final Map<String,Texture> atlas=new HashMap<>();
    private final Set<String> logged=new HashSet<>();
    private final Map<String,Boolean> verified=new HashMap<>();
    private VarHandle batch,object,matrix,first,count,custom,colour,collision;
    private final org.joml.Quaternionf tilt=new org.joml.Quaternionf();
    private final ArrayList<QueuedModel<?,?>> sliding=new ArrayList<>();
    private static final boolean TRACE=Boolean.getBoolean("field.smoke");
    private SMap owner;
    private MeshObj snow,marks;
    private Obj snowBase,marksBase;
    private boolean disabled;
    private static VarHandle field(Class<?> c,String name,Class<?> type)throws ReflectiveOperationException {
        return MethodHandles.privateLookupIn(c,MethodHandles.lookup()).findVarHandle(c,name,type);
    }
    public WeatherFX(){
        try{
            if(VERTEX_SIZE!=16)return;
            collision=field(SMap.class,"collisionGeometry_800cbe08",CollisionGeometry.class);
            batch=field(RenderEngine.class,"mainBatch",RenderBatch.class);
            object=field(QueuedModel.class,"obj",Obj.class);
            colour=field(QueuedModel.class,"colour",org.joml.Vector3f.class);
            matrix=field(QueuedModel.class,"transforms",Matrix4f.class);
            first=field(QueuedModel.class,"startVertex",int.class);
            count=field(QueuedModel.class,"vertexCount",int.class);
            custom=field(QueuedModel.class,"texturesUsed",boolean.class);
            GameEngine.EVENTS.register(this);
        }catch(ReflectiveOperationException|RuntimeException e){LOG.warn("WeatherFX kept original renderer",e);}
    }
    private boolean known(String path,long expected){
        return verified.computeIfAbsent(path,p->{
            var crc=new CRC32();
            crc.update(Loader.loadFileSync(p).getBytes());
            return crc.getValue()==expected;
        });
    }
    private void log(String s){
        if(TRACE&&logged.add(s))LOG.info("WeatherFX bound {}",s);
    }
    private Texture texture(String key)throws IOException{
        Texture known=atlas.get(key);
        if(known!=null)return known;
        int w=key.equals("wake")?512:768,h=key.equals("wake")?1:256;
        try(var input=WeatherFX.class.getResourceAsStream(key+".rgba")){
            if(input==null)throw new IOException(key);
            var raw=input.readAllBytes();
            if(raw.length!=w*h*4)throw new IOException("Unexpected lookup dimensions");
            var bytes=MemoryUtil.memAlloc(raw.length);
            try{
                bytes.put(raw).flip();
                Texture tex=Texture.create("WeatherFX "+key,t->{
                    t.data(bytes,w,h);t.wrapS(false);t.wrapT(false);t.magFilter(true);t.minFilter(true);
                });
                tex.persistent=true;
                atlas.put(key,tex);
                return tex;
            }finally{MemoryUtil.memFree(bytes);}
        }
    }
    private void clear(){
        if(snow!=null)snow.delete();
        if(marks!=null)marks.delete();
        snow=marks=null;
        snowBase=marksBase=null;
        for(var t:atlas.values())t.delete();
        atlas.clear();
        logged.clear();
        sliding.clear();
    }
    @EventListener public void frame(RenderEvent e){
        SMap m=currentEngineState_8004dd04 instanceof SMap state?state:null;
        if(m!=owner){clear();owner=m;}
        if(disabled||m==null||!(m.submap instanceof RetailSubmap map))return;
        try{
            var b=(RenderBatch)batch.get(RENDERER);
            boolean law=map.cut==529||map.cut==536||map.cut==538;
            int clut=GPU.getPixel15(962,464)&65535;
            String steps=clut==0x8000?"steps1":"steps0";
            String flakes=clut==0x8000?"snow1":"snow0";
            for(int i=0;i<b.orthoPool.size();i++){
                var q=b.orthoPool.get(i);
                if(!(object.get(q) instanceof MeshObj obj)||obj.meshes.length!=1||
                        q.getClass()!=QueuedModelStandard.class||(boolean)custom.get(q))continue;
                if(law&&obj.name.equals("Law pod trail"))wake(q,obj.meshes[0]);
                if(!obj.name.equals("Snowflake"))continue;
                if(snowBase!=obj){
                    if(snow!=null)snow.delete();
                    snow=copy(obj,true);snowBase=obj;
                }
                if(snow==null)continue;
                float scale=((Matrix4f)matrix.get(q)).m00();
                int size=Math.round(scale);
                if(size<1||size>3||Math.abs(scale-size)>.001f)continue;
                q.texture(texture(flakes)).uvOffset((size-1)/3f,0);
                object.set(q,snow);
                if(TRACE)log(flakes+" size "+size);
            }
            sliding.clear();
            for(int i=0;i<b.modelPool.size();i++){
                var q=b.modelPool.get(i);
                if(!(object.get(q) instanceof MeshObj obj)||!obj.name.equals("Footprints")||
                        obj.meshes.length!=1||q.getClass()!=QueuedModelStandard.class||
                        (boolean)custom.get(q)||(int)count.get(q)!=4)continue;
                if(marksBase!=obj){
                    if(marks!=null)marks.delete();
                    marks=copy(obj,false);marksBase=obj;
                }
                int start=(int)first.get(q);
                if(marks==null||start<0||start>8||start%4!=0)continue;
                q.texture(texture(steps));
                object.set(q,marks);
                if(start==8)sliding.add(q);
                else orientPrint((Matrix4f)matrix.get(q),(CollisionGeometry)collision.get(m));
                if(TRACE)log(steps+" index "+start/4);
            }
            if(sliding.size()>1)balanceSlide();
        }catch(IOException|RuntimeException ex){
            disabled=true;LOG.warn("WeatherFX stopped binding field draws",ex);
        }
    }

    // Read only the actual walking polygon under the print. The engine's regular
    // collision queries also write scratch state, so keep the point test local.
    // Tilting the queued decal leaves its centre, vertices and the actor untouched.
    private void orientPrint(Matrix4f mat,CollisionGeometry geo){
        if(geo==null||geo.normals_08==null||Math.abs(mat.m01())>.001f||Math.abs(mat.m21())>.001f)return;
        float x=mat.m30(),y=mat.m31(),z=mat.m32();
        float closest=4f;
        org.joml.Vector3f ground=null;
        search:for(int i=0;i<geo.primitiveCount_0c;i++){
            var face=geo.primitiveInfo_14[i];
            var n=geo.normals_08[i];
            if(!face.flatEnoughToWalkOn_01||Math.abs(n.y)<2600)continue;
            float error=Math.abs(y+(n.x*x+n.z*z+face._08)/n.y);
            if(error>=closest)continue;
            for(int j=0;j<face.vertexCount_00;j++){
                var edge=geo.vertexInfo_18[face.vertexInfoOffset_02+j];
                if(edge.x_00*x+edge.z_02*z+edge._04<0)continue search;
            }
            closest=error;ground=n;
        }
        if(ground==null||ground.x==0&&ground.z==0)return;
        float sign=Math.signum(ground.y);
        tilt.rotationTo(0,1,0,ground.x*sign,ground.y*sign,ground.z*sign);
        mat.rotateLocal(tilt).setTranslation(x,y,z);
        log("print slope");
    }

    // A skid emits on every movement tick. As the actor slows, several
    // subtractive stamps can occupy one patch of snow and clip it to black.
    // Share that patch's density without changing the path or lifetime.
    private void balanceSlide(){
        for(int i=0;i<sliding.size();i++){
            var q=sliding.get(i);
            var a=(Matrix4f)matrix.get(q);
            float overlap=0;
            float r2=17*17*(a.m20()*a.m20()+a.m21()*a.m21()+a.m22()*a.m22());
            if(r2<1e-5f)continue;
            for(int j=0;j<sliding.size();j++)if(j!=i){
                var b=(Matrix4f)matrix.get(sliding.get(j));
                float x=a.m30()-b.m30(),y=a.m31()-b.m31(),z=a.m32()-b.m32();
                float k=Math.max(0,1-(x*x+y*y+z*z)/r2);
                overlap+=k*k;
            }
            if(overlap>0)((org.joml.Vector3f)colour.get(q)).div(1+.75f*overlap);
        }
        sliding.clear();
    }

    // Reference the same triangle strips, with independent UVs. The existing mesh and
    // its draw-time texture callback stay intact whichever mod registered first.
    private MeshObj copy(MeshObj obj,boolean flake){
        Mesh mesh=obj.meshes[0];
        var blend=flake?Translucency.B_PLUS_F:Translucency.B_MINUS_F;
        if(!mesh.textured()||mesh.translucencyMode()!=blend)return null;
        float[] a=mesh.vertices();
        if(a.length!=(flake?4:12)*16||
                !known("shadow.tim",0x6c9f3fddL)||!known("SUBMAP/darker_shadow.tim",0x571103c3L))return null;
        if(!flake&&(!known("SUBMAP/left_foot.tim",0x9a8365f4L)||!known("SUBMAP/right_foot.tim",0x8702fe1dL)))return null;
        var strip=new PolyBuilder("WeatherFX "+obj.name,VertexOrder.TRIANGLE_STRIP).bpp(Bpp.BITS_24).translucency(blend);
        if(!obj.useBackfaceCulling())strip.disableBackfaceCulling();
        for(int j=0;j<a.length/16;j++){
            int i=j*16,k=j/4;
            int u=(j>>(flake?1:0))&1,v=(j>>(flake?0:1))&1;
            boolean disk=flake||k==2;
            boolean nativeUV=a[i+9]==(flake?63:95);
            float s=(k*256+.5f+255*u)/768f,t=(.5f+255*v)/256f;
            float expectedU=nativeUV?(disk?24*u:96+16*(k+u)):flake?s*3:s;
            float expectedV=nativeUV?(disk?64+24*v:32*v):t;
            if((!nativeUV&&a[i+9]!=(flake?416:448))||a[i+10]!=(disk?29756:30270)||a[i+15]!=14||
                    Math.abs(a[i+7]-expectedU)>.0001f||Math.abs(a[i+8]-expectedV)>.0001f)return null;
            strip.addVertex(a[i],a[i+1],a[i+2]).uv(s,t).rgb(a[i+11],a[i+12],a[i+13]);
        }
        var result=strip.build();
        result.persistent=true;
        return result;
    }

    private static final int SEG=96;
    private static boolean join(float[] a,int end,int start){
        // Storage order changes when the segment pool reuses a slot. Match the
        // projected left AND right ends instead of assuming adjacent indices.
        return a[end+32]==a[start]&&a[end+33]==a[start+1]&&
               a[end+80]==a[start+16]&&a[end+81]==a[start+17];
    }
    private void wake(QueuedModel<?,?> q,Mesh mesh)throws IOException{
        if(mesh.textured()||mesh.translucencyMode()!=Translucency.B_PLUS_F)return;
        float[] a=mesh.vertices();
        if(a.length==0||a.length%SEG!=0||a.length>24*SEG)return;
        for(int i=0;i<a.length;i+=16){
            if(a[i+15]!=12||a[i+9]!=32||a[i+11]!=a[i+12]||
                    Math.abs(a[i+11]-a[i+13]*(64f/255))>.0001f)return;
        }
        Texture profile=texture("wake");
        // This object is streamed by the engine and discarded after this draw.
        // Leave every XYZ and depth value untouched. Interpolate the original fade
        // at shared ends rather than presenting individual flat-colour panels.
        for(int seg=0;seg<a.length;seg+=SEG){
            int next=-1;
            for(int other=0;other<a.length;other+=SEG)
                if(other!=seg&&join(a,seg,other)){next=other;break;}
            for(int n=0;n<6;n++){
                int j=seg+n*16;
                a[j+7]=(n==0||n==2||n==4)?0f:1f;
                a[j+8]=.5f;
                a[j+9]=416;
                a[j+15]=14;
                if(next!=-1&&(n==2||n==4||n==5)){
                    for(int c=11;c<=13;c++)a[j+c]=a[next+c];
                }
            }
        }
        mesh.update();
        q.texture(profile);
        log("Law Pod trail");
    }
}
