package seraphim.particles;

import seraphim.pixel.Art.Access;
import java.nio.ByteBuffer;
import java.util.IdentityHashMap;
import legend.core.gpu.Bpp;
import legend.core.renderer.*;
import legend.game.combat.Battle;
import legend.game.combat.effects.EffectManagerData6c;
import legend.game.combat.particles.*;
import legend.game.modding.events.RenderEvent;
import legend.game.scripting.ScriptLifecycleEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;

import static java.lang.Math.*;
import static legend.core.GameEngine.*;
import static legend.game.EngineStates.currentEngineState_8004dd04;
import static legend.game.scripting.ScriptLifecycleEvent.Lifecycle.*;
import static legend.game.tmd.TmdObjLoader.VERTEX_SIZE;

/** Isolate particle sampling to the draws issued by one actual battle effect. */
@Mod(id="particle_fx",version="^3.0.0")
public final class ParticleFX {
    private static final Logger LOG=LogManager.getLogger(ParticleFX.class);
    private final IdentityHashMap<ParticleEffectData98,Surface> surfaces=new IdentityHashMap<>();
    private Access batch,object;
    private int first;
    private ParticleEffectData98 pending;
    private boolean disabled;

    public ParticleFX() {
        try {
            batch=new Access(RenderEngine.class,"mainBatch",RenderBatch.class);
            object=new Access(QueuedModel.class,"obj",Obj.class);
            EVENTS.register(this);
        } catch(ReflectiveOperationException|RuntimeException e) {
            LOG.warn("ParticleFX unavailable on this engine",e);
        }
    }

    @EventListener public void cleanup(RenderEvent event) {
        if(!surfaces.isEmpty() && !(currentEngineState_8004dd04 instanceof Battle)) {
            surfaces.values().forEach(Surface::release);
            surfaces.clear();
            pending=null;
        }
    }

    @EventListener public void script(ScriptLifecycleEvent event) {
        var stage=event.getLifecycle();
        if(stage!=PRE_RENDER_CALLBACK && stage!=POST_RENDER_CALLBACK && stage!=PRE_DEALLOCATE)return;
        if(!(currentEngineState_8004dd04 instanceof Battle))return;
        var state=SCRIPTS.getState(event.scriptIndex);
        if(state==null || !(state.innerStruct_00 instanceof EffectManagerData6c<?> manager)
            || !(manager.effect_44 instanceof ParticleEffectData98 p))return;
        Class<?> kind=p.getClass();
        if(kind!=QuadParticle.class && kind!=PixelParticle.class && kind!=LineParticle.class)return;
        if(stage==PRE_DEALLOCATE) {
            Surface resource=surfaces.remove(p);
            if(resource!=null)resource.release();
            return;
        }
        if(disabled)return;
        try {
            var queue=((RenderBatch)batch.get(RENDERER)).orthoPool;
            if(stage==PRE_RENDER_CALLBACK){first=queue.size();pending=p;return;}
            if(pending!=p)return;
            pending=null;
            if(queue.size()<=first)return;
            Surface s=surfaces.get(p);
            if(s==null) {
                s=kind==QuadParticle.class?Tile.create(p.obj):new Falloff(kind==LineParticle.class);
                if(s==null)return;
                surfaces.put(p,s);
                LOG.info("ParticleFX filtering {} on script {}",kind.getSimpleName(),event.scriptIndex);
            }
            if(!s.refresh(p))return;
            for(int i=first;i<queue.size();i++) {
                if(!(queue.get(i) instanceof QueuedModelStandard q))continue;
                Obj base=(Obj)object.get(q);
                if(kind==LineParticle.class) {
                    if(!lineProfile(base))continue;
                } else {
                    if(base!=(kind==PixelParticle.class?RENDERER.opaqueQuad:p.obj))continue;
                    object.set(q,s.proxy);
                }
                q.texture(s.texture);
            }
        } catch(RuntimeException ex) {
            disabled=true;
            LOG.warn("ParticleFX disabled on incompatible draw data",ex);
        }
    }

    private static boolean lineProfile(Obj obj) {
        // LineParticle allocates a fresh streaming mesh per segment. The original
        // endpoint colours and length remain intact. Centre each strip on the
        // path so that it meets the next strip at turns.
        if(!(obj instanceof MeshObj m) || !"Line particle".equals(obj.name) || m.meshes.length!=1)return false;
        Mesh mesh=m.meshes[0];
        if(mesh.translucencyMode()!=Translucency.B_PLUS_F || mesh.textured())return false;
        float[] v=mesh.vertices();
        if(v.length!=4*VERTEX_SIZE)return false;
        for(int i=0;i<v.length;i+=VERTEX_SIZE){
            v[i+7]=v[i];
            v[i+8]=.5f;
            v[i]=(v[i]-.5f)*Falloff.SPAN;
            v[i+9]=0x1a0;
            v[i+15]=(int)v[i+15]|2;
        }
        mesh.update();
        return true;
    }

    private abstract static class Surface {
        Texture texture;
        Obj proxy;
        boolean refresh(ParticleEffectData98 p){return true;}
        void release(){if(proxy!=null)proxy.delete();if(texture!=null)texture.delete();}
        void upload(ByteBuffer pixels,int w,int h) {
            pixels.flip();
            if(texture==null) texture=Texture.create("ParticleFX",b->{
                b.data(pixels,w,h);b.minFilter(true);b.magFilter(true);b.wrapS(false);b.wrapT(false);
            });
            else texture.data(0,0,w,h,TextureDataType.UBYTE,pixels);
        }
    }

    private static final class Falloff extends Surface {
        // Integral of exp(-pi*x*x) is one, matching one native pixel of energy.
        static final float SPAN=2.8f;
        Falloff(boolean line) {
            int h=line?1:64;
            ByteBuffer pixels=ByteBuffer.allocateDirect(64*h*4);
            for(int y=0;y<h;y++)for(int x=0;x<64;x++) {
                double dx=SPAN*((x+.5)/64-.5), dy=SPAN*((y+.5)/h-.5);
                byte light=(byte)round(255*exp(-PI*(dx*dx+dy*dy)));
                pixels.put(light).put(light).put(light).put((byte)255);
            }
            upload(pixels,64,h);
            if(!line)proxy=new QuadBuilder("ParticleFX point").bpp(Bpp.BITS_24)
                .translucency(Translucency.B_PLUS_F).pos(.5f-SPAN/2,.5f-SPAN/2,0)
                .posSize(SPAN,SPAN).uv(0,0).uvSize(1,1).build();
        }
    }

    private static final class Tile extends Surface {
        private final int x,y,w,h,cx,cy,scale;
        private final Obj original;
        private final Translucency mode;
        private final int[] words,palette=new int[16];
        private ByteBuffer buffer;
        private boolean dirty=true,eligible;
        private static final int PAD=2;

        static Tile create(Obj obj) {
            if(!(obj instanceof MeshObj m) || !"Particle".equals(obj.name) || m.meshes.length!=1)return null;
            Mesh mesh=m.meshes[0];
            var mode=mesh.translucencyMode();
            // Half-blended or opaque sprites cannot fade to additive black.
            if(mode==null || mode==Translucency.HALF_B_PLUS_HALF_F || !mesh.textured())return null;
            float[] v=mesh.vertices();
            if(v.length!=4*VERTEX_SIZE || ((int)v[9]&0x180)!=0)return null;
            int w=(int)(v[2*VERTEX_SIZE+7]-v[7]), h=(int)(v[VERTEX_SIZE+8]-v[8]);
            int page=(int)v[9], clut=(int)v[10];
            int x=(page&15)*64+(int)v[7]/4, y=((page&16)<<4)+(int)v[8];
            int cx=(clut&63)*16, cy=clut>>6;
            if(w<4 || w>256 || h<1 || h>256 || w%4!=0 || (int)v[7]%4!=0 ||
               x<0 || x+w/4>1024 || y<0 || y+h>512 || cy<0 || cy>=512)return null;
            return new Tile(obj,mode,x,y,w,h,cx,cy);
        }
        Tile(Obj obj,Translucency mode,int x,int y,int w,int h,int cx,int cy) {
            this.original=obj;this.mode=mode;
            this.x=x;this.y=y;this.w=w;this.h=h;this.cx=cx;this.cy=cy;
            scale=max(w,h)<=64?4:1;
            words=new int[w*h/4];
        }

        @Override boolean refresh(ParticleEffectData98 p) {
            if(p.obj!=original)return false;
            // The script can change a TIM or cycle its palette. Compare the actual
            // words without tying the animation to wall time or the frame rate.
            for(int i=0;i<16;i++) {
                int c=GPU.getPixel15(cx+i,cy);
                if(c!=palette[i]){palette[i]=c;dirty=true;}
            }
            for(int row=0,i=0;row<h;row++)for(int k=0;k<w/4;k++,i++) {
                int word=GPU.getPixel15(x+k,y+row);
                if(word!=words[i]){words[i]=word;dirty=true;}
            }
            if(!dirty)return eligible;
            dirty=false;
            eligible=false;
            boolean lit=false;
            for(int word:words)for(int bit=0;bit<16;bit+=4) {
                int c=palette[word>>bit&15]&0xffff;
                if(c!=0 && c<0x8000)return false;
                lit|=(c&0x7fff)!=0;
            }
            if(!lit)return false;
            resample();
            if(proxy==null) {
                float u=.5f+(float)PAD/w, v=.5f+(float)PAD/h;
                proxy=new QuadBuilder("ParticleFX padded tile").bpp(Bpp.BITS_24).translucency(mode)
                    .pos(-u,-v,0).posSize(2*u,2*v).uv(0,0).uvSize(1,1).build();
            }
            eligible=true;
            return true;
        }

        // Mitchell-Netravali reconstruction on the individual sprite, with
        // black outside its own bounds. Never read a neighbouring atlas cell.
        private static double kernel(double a) {
            a=abs(a);
            if(a<1)return ((21*a-36)*a*a+16)/18;
            if(a<2)return (((-7*a+36)*a-60)*a+32)/18;
            return 0;
        }
        private static byte channel(double value) {return (byte)round(max(0,min(31,value))*255/31);}
        // Each 4x sample repeats one of four fractional offsets from the lower texel.
        private static final double[][] WEIGHTS=new double[4][4];
        static {
            for(int phase=0;phase<4;phase++) {
                double u=(phase+.5)/4-.5;
                for(int tap=0;tap<4;tap++)WEIGHTS[phase][tap]=kernel(u-floor(u)+1-tap);
            }
        }
        private void resample() {
            int width=(w+2*PAD)*scale,height=(h+2*PAD)*scale;
            if(buffer==null)buffer=ByteBuffer.allocateDirect(width*height*4);
            buffer.clear();
            if(scale==1) {
                // Native-size tiles only need a palette lookup and black padding.
                for(int y=-PAD;y<h+PAD;y++)for(int x=-PAD;x<w+PAD;x++) {
                    int c=x<0 || x>=w || y<0 || y>=h?0:palette[words[(y*w+x)>>2]>>(4*(x&3))&15];
                    buffer.put(channel(c&31)).put(channel(c>>5&31)).put(channel(c>>10&31)).put((byte)255);
                }
                upload(buffer,width,height);
                return;
            }
            for(int j=0;j<height;j++)for(int i=0;i<width;i++) {
                int a=((i-2)>>2)-PAD,b=((j-2)>>2)-PAD;
                double[] wx=WEIGHTS[i&3],wy=WEIGHTS[j&3];
                double r=0,g=0,blue=0;
                for(int yy=max(0,b-1);yy<=min(h-1,b+2);yy++) {
                    double rowWeight=wy[yy-b+1];
                    for(int xx=max(0,a-1);xx<=min(w-1,a+2);xx++) {
                        double weight=rowWeight*wx[xx-a+1];
                        int c=palette[words[(yy*w+xx)>>2]>>(4*(xx&3))&15];
                        r+=(c&31)*weight;g+=(c>>5&31)*weight;blue+=(c>>10&31)*weight;
                    }
                }
                buffer.put(channel(r)).put(channel(g)).put(channel(blue)).put((byte)255);
            }
            upload(buffer,width,height);
        }
    }
}
