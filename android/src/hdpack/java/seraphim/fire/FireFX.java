package seraphim.fire;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;

import legend.core.GameEngine;
import legend.core.renderer.Mesh;
import legend.core.renderer.Texture;
import legend.core.renderer.Translucency;
import legend.game.modding.events.RenderEvent;
import legend.game.modding.events.submap.SubmapLoadEvent;
import legend.game.submap.RetailSubmap;
import legend.game.submap.SMap;
import legend.game.submap.SubmapState;
import legend.game.tim.Tim;
import legend.game.tmd.TmdMeshObj;
import legend.game.types.Model124;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;
import org.lwjgl.system.MemoryUtil;
import static legend.game.EngineStates.currentEngineState_8004dd04;
import static legend.game.Graphics.vsyncMode_8007a3b8;
import static legend.game.tmd.TmdObjLoader.VERTEX_SIZE;

/** The first object using this quad owns the PSX texture copy clock for the entire group. */
@Mod(id="fire_fx",version="^3.0.0")
public final class FireFX {
    private static final Logger LOG=LogManager.getLogger(FireFX.class);
    private static final int W=160,H=280,COLS=8,ROWS=4;
    // Only the additive copy of this sheet. The shadow version on Disc 3 is subtractive.
    private static final Map<Integer,Integer> SLOTS=Map.ofEntries(
        Map.entry(35,4),Map.entry(189,6),Map.entry(190,5),Map.entry(191,2),
        Map.entry(192,4),Map.entry(193,3),Map.entry(194,7),Map.entry(195,9),
        Map.entry(196,3),Map.entry(197,4),Map.entry(658,5));
    private static final short[] SEQUENCE={
        -32766,0,0,16,28,4,0,8,0,12,0,0,28,4,28,8,28,12,28,0,56,-1
    };
    private final VarHandle textures;
    private WeakReference<RetailSubmap> pending;

    public FireFX() {
        VarHandle field=null;
        try {
            field=MethodHandles.privateLookupIn(RetailSubmap.class,MethodHandles.lookup())
                .findVarHandle(RetailSubmap.class,"pxls",List.class);
        } catch(ReflectiveOperationException error) {
            LOG.warn("FireFX could not verify retail textures on this engine build",error);
        }
        textures=field;
        if(field!=null) GameEngine.EVENTS.register(this);
    }

    @EventListener
    public void loaded(SubmapLoadEvent event) {
        pending=null;
        if(!(event.getSubmap() instanceof RetailSubmap map)) return;
        Integer slot=SLOTS.get(map.cut);
        if(slot==null || slot>=map.objects.size()) return;
        List<?> sheets=(List<?>)textures.get(map);
        if(slot>=sheets.size() || !(sheets.get(slot) instanceof Tim tim)) return;
        CRC32 hash=new CRC32();
        hash.update(tim.getData().getBytes());
        if(hash.getValue()==2497951216L) pending=new WeakReference<>(map);
    }

    // SubmapLoadEvent precedes initModel. Wait until the engine has created its shared TMD mesh.
    @EventListener
    public void frame(RenderEvent event){
        if(pending==null || !(currentEngineState_8004dd04 instanceof SMap state)) return;
        RetailSubmap map=pending.get();
        if(map==null || map!=state.submap){pending=null;return;}
        if(state.smapLoadingStage_800cb430!=SubmapState.RENDER_SUBMAP_12 &&
           state.smapLoadingStage_800cb430!=SubmapState.WAIT_FOR_FADE_IN) return;
        pending=null;
        int slot=SLOTS.get(map.cut);
        try {
            var sobj=state.sobjs_800c6880[slot].innerStruct_00;
            Model124 model=sobj.model_00;
            if(sobj.texture!=null || model.modelParts_00.length!=1 ||
               !Arrays.equals(model.animationMetrics_d0[0],SEQUENCE) ||
               model.modelParts_00[0].tmd_08.n_primitive_14!=1 ||
               !(model.modelParts_00[0].tmd_08.getObj() instanceof TmdMeshObj obj) ||
               obj.meshes.length!=1) return;
            var mesh=obj.meshes[0];
            var v=mesh.vertices();
            if(!mesh.textured() || !mesh.translucent() || mesh instanceof Flame ||
               v.length!=4*VERTEX_SIZE) return;
            int u=model.uvAdjustments_9d.tpageX%64*4, y=model.uvAdjustments_9d.tpageY%256;
            for(int j=0;j<4;j++){
                int i=j*VERTEX_SIZE;
                if(v[i]!=(j<2?-20:20) || v[i+1]!=(j%2==0?30:-30) ||
                   v[i+7]!=u+(j<2?0:15) || v[i+8]!=y+(j%2==0?27:0) ||
                   ((int)v[i+9]&0x1e0)!=0x20) return;
            }
            obj.meshes[0]=new Flame(mesh,model,map.cut==194);
            LOG.info("FireFX cut {} bound shared flame at slot {}",map.cut,slot);
        } catch(IOException | RuntimeException ex){
            LOG.warn("FireFX kept the original in cut "+map.cut,ex);
        }
    }

    private static Texture atlas(boolean pit) throws IOException {
        int rows=pit?8:ROWS;
        try(var file=FireFX.class.getResourceAsStream(pit?"pit194.rgba":"flame.rgba")){
            if(file==null) throw new IOException("Missing emission data");
            var bytes=MemoryUtil.memAlloc(W*H*COLS*rows*4);
            try {
                byte[] chunk=new byte[65536];
                var input=new java.io.DataInputStream(file);
                while(bytes.hasRemaining()){
                    int n=Math.min(chunk.length,bytes.remaining());
                    input.readFully(chunk,0,n);
                    bytes.put(chunk,0,n);
                }
                if(input.read()!=-1)throw new IOException("Bad emission data");
                bytes.flip();
                return Texture.create("Field flame",t->{
                    t.data(bytes,W*COLS,H*rows);
                    t.minFilter(true); t.magFilter(true);
                    t.wrapS(false); t.wrapT(false);
                });
            } finally {MemoryUtil.memFree(bytes);}
        }
    }

    private static final class Flame implements Mesh {
        final Mesh mesh;
        final Model124 clock;
        final Texture texture;
        final boolean pit;
        int last=-1, previous=-1, phase;

        Flame(Mesh mesh,Model124 model,boolean pit) throws IOException {
            this.mesh=mesh;
            clock=model;
            this.pit=pit;
            texture=atlas(pit);
        }
        void bind() {
            // The ninth tile is the VRAM copy destination. Eight source cells each last two
            // texture ticks. Use model interpolation between them, preserving pause and speed.
            int offset=(2-clock.usArr_ba[0])*2;
            if(vsyncMode_8007a3b8==1) offset+=(clock.subFrameIndex+1)&1;
            int frame=((clock.usArr_ac[0]+7)*4+offset)&31;
            // 194 has twice as many intermediate heat maps. Advance only when the
            // original texture clock advances, including its 31-to-0 wrap. Multiple
            // passes for this shared mesh on one tick cannot advance it again.
            if(pit){
                if(previous==-1) phase=frame;
                else if(clock.animateTextures_ec[0]) phase=(phase+((frame-previous)&31))&63;
                previous=frame;
                frame=phase;
            }
            if(last!=-1 && !clock.animateTextures_ec[0]) frame=last;
            if(frame!=last) {
                last=frame;
                var v=mesh.vertices();
                for(int j=0;j<4;j++) {
                    int i=j*VERTEX_SIZE;
                    if(pit){
                        // Register the emitting bed to the 194 bowl. Leave the tip's
                        // headroom intact and stop the lower edge behind the front lip.
                        v[i]=(j<2?-20:20)+2.24f;
                        v[i+1]=(j%2==0?19.4f:-30f);
                    }
                    v[i+7]=(frame%COLS*W+.5f+(j<2?0:W-1))/(COLS*W);
                    v[i+8]=(frame/COLS*H+.5f+(j%2==0?H-1:0))/((pit?8:ROWS)*H);
                    v[i+9]=0x180|0x20;
                    v[i+11]=v[i+12]=v[i+13]=2.55f;
                }
                mesh.update();
            }
            texture.use(0);
        }
        public void draw(){bind();mesh.draw();}
        public void draw(int start,int count){bind();mesh.draw(start,count);}
        public void update(){mesh.update();}
        public void delete(){texture.delete();mesh.delete();}
        public void attribute(int index,long offset,int size,int stride){mesh.attribute(index,offset,size,stride);}
        public float[] vertices(){return mesh.vertices();}
        public boolean textured(){return mesh.textured();}
        public boolean translucent(){return mesh.translucent();}
        public Translucency translucencyMode(){return mesh.translucencyMode();}
    }
}
