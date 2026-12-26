package seraphim.light;

import legend.core.renderer.*;
import legend.game.combat.effects.*;
import legend.game.scripting.ScriptLifecycleEvent;
import static legend.core.GameEngine.*;
import static legend.game.scripting.ScriptLifecycleEvent.Lifecycle.*;
import static legend.game.tmd.TmdObjLoader.VERTEX_SIZE;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.IdentityHashMap;
import org.joml.Vector3f;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Restrict draw changes to the exact drawables emitted by a known script callback. */
@Mod(id="arc_light",version="^3.0.0")
public final class ArcLight {
    private static final Logger LOG=LogManager.getLogger(ArcLight.class);
    private static final int S=VERTEX_SIZE;
    private final IdentityHashMap<Vector3f[],Ice> jets=new IdentityHashMap<>();
    private VarHandle batchField,queued;
    private int watched=-1,first,iceWatch=-1,iceFirst;
    private Ice activeIce;
    private boolean failed;
    private int reported;
    private static final boolean PROBE=Boolean.getBoolean("arc.probe");

    public ArcLight(){
        try{
            batchField=MethodHandles.privateLookupIn(RenderEngine.class,MethodHandles.lookup())
                .findVarHandle(RenderEngine.class,"mainBatch",RenderBatch.class);
            queued=MethodHandles.privateLookupIn(QueuedModel.class,MethodHandles.lookup())
                .findVarHandle(QueuedModel.class,"obj",Obj.class);
        }catch(ReflectiveOperationException e){
            LOG.warn("Arc Light could not access the render queue on this engine version",e);
            return;
        }
        EVENTS.register(this);
    }
    private RenderBatch batch(){return (RenderBatch)batchField.get(RENDERER);}
    private static final class Ice {
        final FrozenJetEffect28 deformer;
        MeshObj model;
        float[] backup;
        Texture texture;
        void attach(MeshObj obj){
            model=obj;
            if(texture!=null || deformer._18!=9 || deformer.vertices_0c.length!=81 || obj.meshes.length!=1
                || !obj.name.contains("DEFF index 9 (flags 03036300)"))return;
            Mesh mesh=obj.meshes[0];var v=mesh.vertices();
            if(v.length!=256*S || (int)v[10]!=0x797f || ((int)v[9]&31)!=13)return;
            for(int j=0;j<v.length;j+=S){
                int i=(int)v[j+3];
                if(i<0||i>=81||v[j]!=deformer.verticesCopy_1c[i].x||v[j+2]!=deformer.verticesCopy_1c[i].z)return;
            }
            // The original material is a 64x64 4bpp tile. Keep the current
            // resident palette and use the engine's repeating linear sampler.
            var pixels=org.lwjgl.system.MemoryUtil.memAlloc(64*64*4);
            try {
                int[] colours=new int[16];
                for(int c=0;c<16;c++)colours[c]=GPU.getPixel15(1008+c,485);
                for(int y=0;y<64;y++)for(int x=0;x<64;x++){
                    int idx=GPU.getPixel15(880+x/4,128+y)>>((x&3)*4)&15;
                    int colour=colours[idx];
                    for(int bit=0;bit<=10;bit+=5)pixels.put((byte)(((colour>>bit)&31)*255/31));
                    pixels.put((byte)255);
                }
                pixels.flip();
                texture=Texture.create("Frozen Jet ice",b->{
                    b.data(pixels,64,64);b.wrapS(true);b.wrapT(true);b.minFilter(true);b.magFilter(true);
                });
            } finally {org.lwjgl.system.MemoryUtil.memFree(pixels);}
            backup=v.clone();
            for(int j=0;j<v.length;j+=S){
                int id=(int)v[j+3],row=id/9,col=id%9;
                // UVs in adjacent columns formerly jumped from 0 to 62 at
                // the same vertex. Use the shared index on both sides.
                v[j+7]=row*.5f+.5f/64;
                v[j+8]=(1-col)*.5f+.5f/64;
                v[j+9]=((int)v[j+9]&0x60)|0x180;
                float edge=Math.min(Math.min(row,8-row),Math.min(col,8-col));
                float weight=edge==0?0:edge==1?.68f:1;
                for(int c=11;c<=13;c++)v[j+c]*=weight;
            }
            mesh.update();
            if(PROBE)System.out.println("ARC_LIGHT wrapped ice page and feathered perimeter");
        }
        void detach(){
            if(backup!=null){
                var mesh=model.meshes[0];
                System.arraycopy(backup,0,mesh.vertices(),0,backup.length);
                mesh.update();texture.delete();
            }
            sync(deformer.verticesCopy_1c);
        }
        Ice(FrozenJetEffect28 jet){deformer=jet;}
        int sync(Vector3f[] positions){
            if(model==null)return 0;
            int updates=0;
            for(var mesh:model.meshes){
                var v=mesh.vertices();
                int changed=0;
                for(int j=0;j<v.length;j+=S){
                    int i=(int)v[j+3];
                    if(i<0 || i>=positions.length || v[j]!=positions[i].x || v[j+2]!=positions[i].z)continue;
                    if(v[j+1]!=positions[i].y){v[j+1]=positions[i].y;changed++;}
                }
                if(changed>0)mesh.update();
                updates+=changed;
            }
            return updates;
        }
    }
    @EventListener public void effect(ScriptLifecycleEvent event){
        var step=event.getLifecycle();
        if(step!=PRE_RENDER_CALLBACK && step!=POST_RENDER_CALLBACK && step!=POST_TICK_CALLBACK && step!=PRE_DEALLOCATE)return;
        if(step==POST_RENDER_CALLBACK && iceWatch==event.scriptIndex){
            iceWatch=-1;
            var pool=batch().modelPool;
            for(int j=iceFirst;j<pool.size();j++){
                var item=pool.get(j);
                if(queued.get(item)==activeIce.model)item.texture(activeIce.texture);
            }
            activeIce=null;
        }
        if(step==POST_RENDER_CALLBACK && watched!=event.scriptIndex)return;
        var state=SCRIPTS.getState(event.scriptIndex);
        if(state==null)return;
        Object object=state.innerStruct_00;
        Object payload=object instanceof EffectManagerData6c<?> e?e.effect_44:object;
        try{
            if(payload instanceof FrozenJetEffect28 f){
                if(step==POST_TICK_CALLBACK)jets.computeIfAbsent(f.vertices_0c,k->new Ice(f));
                if(step==PRE_DEALLOCATE){
                    var jet=jets.remove(f.vertices_0c);
                    if(jet!=null)jet.detach();
                }
                return;
            }
            if(step==PRE_RENDER_CALLBACK && payload instanceof DeffTmdRenderer14 d && !jets.isEmpty() && d.tmd_08!=null){
                var jet=jets.get(d.tmd_08.vert_top_00);
                if(jet!=null && d.tmd_08.getObj() instanceof MeshObj m){
                    if(jet.model==null)jet.attach(m);
                    if(jet.texture!=null){
                        activeIce=jet;
                        iceWatch=event.scriptIndex;
                        iceFirst=batch().modelPool.size();
                    }
                    int n=jet.sync(jet.deformer.vertices_0c);
                    if(n!=0)report(8,m.name,n);
                }
                return;
            }
            if(!(payload instanceof ElectricityEffect38 || payload instanceof ThunderArrowEffect1c)) return;
            if(step==PRE_RENDER_CALLBACK){
                watched=event.scriptIndex;first=batch().orthoPool.size();
            }else if(step==POST_RENDER_CALLBACK){
                watched=-1;
                var pool=batch().orthoPool;
                for(int i=first;i<pool.size();i++){
                    var entry=pool.get(i);
                    if(!(entry instanceof QueuedModelStandard) || !(queued.get(entry) instanceof MeshObj obj) || obj.meshes.length!=1)continue;
                    int family=switch(obj.name){
                        case "Electricity effect type 0" -> 1;
                        case "Lightning effect type 1" -> 2;
                        case "Thunder arrow effect" -> 4;
                        default -> 0;
                    };
                    if(family==0 || (family==4)!=(payload instanceof ThunderArrowEffect1c))continue;
                    var source=obj.meshes[0];
                    if(source.textured() || source.translucencyMode()!=Translucency.B_PLUS_F)continue;
                    int count,skip;
                    if(payload instanceof ElectricityEffect38 bolt){
                        skip=family==1 && bolt.hasMonochromeBase_29?3:0;
                        count=(bolt.boltSegmentCount_28-1)*(family==2 && !bolt.type1RendererType_18?2:1);
                    }else{
                        count=((ThunderArrowEffect1c)payload).count_0c-1;skip=0;
                    }
                    var replacement=ribbon(source.vertices(),count,skip);
                    if(replacement!=null){
                        // PolyBuilder already scheduled deletion of the source. Follow its frame lifetime.
                        replacement.delete();
                        queued.set(entry,replacement);
                        report(family,obj.name,source.vertices().length/S);
                    }
                }
            }
        }catch(RuntimeException e){
            if(!failed)LOG.warn("Arc Light left an unsupported effect unchanged",e);
            failed=true;watched=-1;
        }
    }
    void report(int bit,String name,int n){
        if(PROBE && (reported&bit)==0){
            System.out.println("ARC_LIGHT "+name+" vertices="+n);reported|=bit;
        }
    }
    // Cross-section of the core, coloured fringe and soft corona. The two old
    // halves overlap at centre on Thunder Arrow, producing a one-pixel hot seam.
    private static final float[] X={-1.67f,-.95f,-.52f,-.26f,-.095f,0,.095f,.26f,.52f,.95f,1.67f};
    private static final float[] OUT={0,.072f,.245f,.54f,.75f,.93f,.75f,.54f,.245f,.072f,0};
    private static final float[] IN={0,0,.015f,.068f,.34f,1,.34f,.068f,.015f,0,0};
    private static float mix(float a,float b,float t){return a+t*(b-a);}
    // Only the vertex data changes between frames of a bolt. Keep one immutable
    // index layout so a change in segment count cannot grow a cache indefinitely.
    private int[] ribbonIndices;
    private MeshObj ribbon(float[] input,int run,int skip){
        int stride=(24+skip)*S;
        if(run<1 || run>512 || input.length==0 || input.length%(run*stride)!=0)return null;
        int segments=input.length/stride;
        if(segments>4096)return null;
        int bands=X.length,rows=4;
        float[] vertices=new float[segments*rows*bands*S];
        int indexCount=segments*(rows-1)*(bands-1)*6;
        if(ribbonIndices==null || ribbonIndices.length!=indexCount){
            int[] indices=new int[indexCount];
            int n=0;
            for(int k=0;k<segments;k++)for(int j=1;j<rows;j++)for(int m=1;m<bands;m++){
                int r=(k*rows+j)*bands+m;
                indices[n++]=r-bands-1; indices[n++]=r-bands; indices[n++]=r-1;
                indices[n++]=r-1; indices[n++]=r-bands; indices[n++]=r;
            }
            ribbonIndices=indices;
        }
        int pos=0;
        for(int k=0;k<segments;k++){
            int v=k*stride+skip*S;
            // Two complete gradients on either side of the same centreline.
            // Read both outer bounds to remove the extra overlap on the second renderer.
            int a=v+2*S,b=v+14*S,c=v,d=v+12*S;
            float ax=.5f*(input[a]+input[b]),ay=.5f*(input[a+1]+input[b+1]);
            float bx=.5f*(input[c]+input[d]),by=.5f*(input[c+1]+input[d+1]);
            float length=(float)Math.hypot(bx-ax,by-ay);
            if(!Float.isFinite(length))return null;
            float z=input[v+2];
            int colA=v+5*S+11,colB=v+S+11;
            float half=Math.min(.28f,4f/Math.max(1f,length));
            boolean root=k%run==0,tip=k%run==run-1;
            for(int j=0;j<rows;j++){
                float t=j==0?0:j==1?half:j==2?1-half:1;
                float px=mix(ax,bx,t),py=mix(ay,by,t);
                float wx=mix(input[a]-input[b],input[c]-input[d],t)*.5f;
                float wy=mix(input[a+1]-input[b+1],input[c+1]-input[d+1],t)*.5f;
                boolean cap=(root && j==0)||(tip && j==rows-1);
                float gain=cap?.11f:1f;
                float size=cap?.17f:1f;
                for(int m=0;m<bands;m++){
                    int p=pos;
                    vertices[p]=px+wx*size*X[m];vertices[p+1]=py+wy*size*X[m];vertices[p+2]=z;
                    vertices[p+9]=input[v+9];vertices[p+15]=input[v+15];
                    for(int f=0;f<3;f++){
                        float glow=mix(input[colA+f],input[colB+f],t);
                        float core=mix(input[colA+6*S+f],input[colB+6*S+f],t);
                        vertices[p+11+f]=gain*(OUT[m]*glow+IN[m]*core);
                    }
                    pos+=S;
                }
            }
        }
        var mesh=RENDERER.api().makeMesh("Arc Light",VertexOrder.TRIANGLES,vertices,ribbonIndices,false,true,Translucency.B_PLUS_F,BufferUsage.STREAMING);
        int[] widths={4,3,2,1,1,4,1};
        for(int i=0,offset=0;i<widths.length;offset+=widths[i++])mesh.attribute(i,offset,widths[i],S);
        return new MeshObj("Arc Light",new Mesh[]{mesh},false);
    }
}

