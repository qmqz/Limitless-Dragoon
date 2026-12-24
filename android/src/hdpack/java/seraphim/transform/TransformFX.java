package seraphim.transform;

import legend.core.GameEngine;
import legend.core.gpu.Bpp;
import legend.core.renderer.*;
import legend.game.combat.effects.EffectManagerData6c;
import legend.game.combat.effects.MonsterDeathEffect34;
import legend.game.combat.effects.WsDragoonTransformationFeathersEffect14;
import legend.game.scripting.ScriptLifecycleEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;
import org.lwjgl.system.MemoryUtil;
import seraphim.pixel.Art.Access;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.CRC32;
import static legend.core.GameEngine.*;
import static legend.game.scripting.ScriptLifecycleEvent.Lifecycle.*;
import static legend.game.tmd.TmdObjLoader.VERTEX_SIZE;

/** Reconstruct the indexed retail sprite after its native renderer queues the visible parts.
 * The positions, visibility, timing, colour, depth, ordering and blend mode stay in that queue. */
@Mod(id="transform_fx",version="^3.0.0")
public final class TransformFX {
    private static final Logger LOG=LogManager.getLogger(TransformFX.class);
    private final Map<Integer,Surface> surfaces=new HashMap<>();
    private Access mainBatch, object;
    private int start=-1, active=-1;

    public TransformFX(){
        try {
            mainBatch=new Access(RenderEngine.class,"mainBatch",RenderBatch.class);
            object=new Access(QueuedModel.class,"obj",Obj.class);
            GameEngine.EVENTS.register(this);
        } catch(ReflectiveOperationException | RuntimeException ex) {
            LOG.warn("TransformFX left original effects in place on this engine build",ex);
        }
    }

    @EventListener public void onScript(ScriptLifecycleEvent event) {
        int id=event.scriptIndex;
        if(event.getLifecycle()==PRE_DEALLOCATE) {
            Surface old=surfaces.remove(id);
            if(old!=null) old.release();
            if(active==id) active=-1;
            return;
        }
        if(event.getLifecycle()==PRE_RENDER_CALLBACK) {
            var state=SCRIPTS.getState(id);
            if(state==null || !(state.innerStruct_00 instanceof EffectManagerData6c<?> fx) ||
                !(fx.effect_44 instanceof MonsterDeathEffect34 || fx.effect_44 instanceof WsDragoonTransformationFeathersEffect14)) return;
            active=id;
            start=((RenderBatch)mainBatch.get(RENDERER)).orthoPool.size();
        } else if(event.getLifecycle()==POST_RENDER_CALLBACK && id==active) {
            active=-1;
            var pool=((RenderBatch)mainBatch.get(RENDERER)).orthoPool;
            if(start>=pool.size()) return;
            Surface surface=surfaces.get(id);
            if(surface==null) {
                try {
                    surface=resolve((Obj)object.get(pool.get(start)));
                } catch(RuntimeException ex) {
                    LOG.warn("TransformFX retained original sprite",ex);
                    surface=SKIP;
                }
                surfaces.put(id,surface);
            }
            if(surface==SKIP) return;
            for(int j=start;j<pool.size();j++){
                var item=pool.get(j);
                if(!(item instanceof QueuedModelStandard) || !(object.get(item) instanceof MeshObj original)
                    || !"Generic sprite".equals(original.name)) continue;
                object.set(item,surface.quad);
                item.texture(surface.texture);
            }
        }
    }

    private record Surface(Obj quad,Texture texture) {
        void release(){if(quad!=null)quad.delete();if(texture!=null)texture.delete();}
    }
    private static final Surface SKIP=new Surface(null,null);
    private static Surface resolve(Obj original) {
        if(!(original instanceof MeshObj source) || !"Generic sprite".equals(source.name) || source.meshes.length!=1) return SKIP;
        var v=source.meshes[0].vertices();
        if(v==null || v.length!=4*VERTEX_SIZE) return SKIP;
        int page=(int)v[9], palette=(int)v[10], u=(int)v[7], t=(int)v[8];
        int w=(int)(v[2*VERTEX_SIZE]-v[0]),h=(int)(v[VERTEX_SIZE+1]-v[1]);
        if(w!=32 || (h!=16 && h!=32) || (page&0x180)!=0 || u<0 || t<0 || u+w>256 || t+h>256) return SKIP;
        for(int j=0;j<4;j++){
            int i=j*VERTEX_SIZE;
            if(v[i]!=((j>>1)*w-w/2) || v[i+1]!=((j&1)*h-h/2) || v[i+7]!=u+(j>>1)*w || v[i+8]!=t+(j&1)*h) return SKIP;
        }
        int[] pixels=new int[w*h];
        var crc=new CRC32();
        for(int y=0;y<h;y++) for(int x=0;x<w;x++){
            int packed=GPU.getPixel15((page&15)*64+(u+x)/4,(page&16)*16+t+y);
            int index=packed>>>(((u+x)&3)*4)&15;
            int colour=GPU.getPixel15((palette&63)*16+index,palette>>>6)&65535;
            pixels[y*w+x]=colour;
            crc.update(colour);
            crc.update(colour>>>8);
        }
        long hash=crc.getValue();
        // Match all three White Silver poses (including the subtractive shadow feather)
        // and the red HUD-DEFF burst used by the actual monster destruction script.
        if(h==16 ? hash!=0xe978abd2L && hash!=0xcdb13cc0L && hash!=0x7bb628f8L : hash!=0x59215ba7L) return SKIP;
        Texture filtered=reconstruct(pixels,w,h);
        try {
            Obj sprite=new QuadBuilder("Transform FX").bpp(Bpp.BITS_24)
                .pos(v[0],v[1],v[2]).posSize(w,h).uv(0,0).uvSize(1,1).build();
            LOG.info("TransformFX matched {}x{} retail sprite {}",w,h,Long.toHexString(hash));
            return new Surface(sprite,filtered);
        } catch(RuntimeException ex) {filtered.delete(); throw ex;}
    }

    private static final int SCALE=8;
    private static final int TAPS=6;
    // Normalised separable weights centred on the PSX texel centres.
    private static double[][] weights(double sigma){
        double[][] a=new double[SCALE][TAPS];
        for(int s=0;s<SCALE;s++) {
            double total=0;
            for(int i=0;i<TAPS;i++) {
                double d=(i-1.5-(s+.5)/SCALE)/sigma;
                total+=a[s][i]=Math.exp(-.5*d*d);
            }
            for(int i=0;i<TAPS;i++) a[s][i]/=total;
        }
        return a;
    }
    private static double ease(double t){
        t=Math.max(0,Math.min(1,t));
        return t*t*(3-2*t);
    }
    private static Texture reconstruct(int[] pixels,int width,int height) {
        boolean feather=height==16;
        int w=width*SCALE,h=height*SCALE;
        var data=MemoryUtil.memAlloc(w*h*4);
        double[][] kernel=weights(feather?.78:.72);
        try{
            for(int y=0;y<h;y++) for(int x=0;x<w;x++){
                double r=0,g=0,b=0,area=0;
                for(int j=0;j<TAPS;j++){
                    int sy=y/SCALE+j-2;
                    if(sy<0 || sy>=height) continue;
                    for(int i=0;i<TAPS;i++) {
                        int sx=x/SCALE+i-2;
                        if(sx<0 || sx>=width) continue;
                        int p=pixels[sy*width+sx];
                        if(p==0) continue;
                        double a=kernel[y%SCALE][j]*kernel[x%SCALE][i];
                        area+=a;
                        r+=a*(p&31);g+=a*((p>>>5)&31);b+=a*((p>>>10)&31);
                    }
                }
                // Keep the narrow feather tip and the broad vane crisp. The dust
                // is an emissive cloud, so integrate its colour without thresholding.
                double k=255.0/31;
                if(feather && area>0) k*=ease((area-.34)/.29)/area;
                if(!feather) k*=ease(Math.min(Math.min(x+.5,w-x-.5),Math.min(y+.5,h-y-.5))/SCALE);
                int red=(int)Math.round(r*k),green=(int)Math.round(g*k),blue=(int)Math.round(b*k);
                data.put((byte)red).put((byte)green).put((byte)blue).put((byte)((red|green|blue)==0?0:255));
            }
            data.flip();
            return Texture.create("Transform FX",t->{
                t.data(data,w,h);
                t.minFilter(true);t.magFilter(true);
                t.wrapS(false);t.wrapT(false);
            });
        } finally {MemoryUtil.memFree(data);}
    }
}


