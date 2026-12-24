package seraphim.sparkles;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.zip.CRC32;
import legend.core.renderer.*;
import legend.game.modding.events.RenderEvent;
import legend.game.submap.SMap;
import legend.game.types.Model124;
import legend.game.unpacker.Loader;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector2f;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;
import org.lwjgl.system.MemoryUtil;

import static java.lang.Math.*;
import static legend.core.GameEngine.*;
import static legend.game.EngineStates.currentEngineState_8004dd04;
import static legend.game.tmd.TmdObjLoader.VERTEX_SIZE;

/** Local filtering for the field save point. No edits to VRAM or the shared renderer. */
@Mod(id="save_point_fx",version="^3.0.0")
public final class SavePointFX {
    private static final Logger LOG=LogManager.getLogger(SavePointFX.class);
    private VarHandle active,sprites,pillar,phase,batch,object,offset;
    private boolean disabled;
    private byte[] lightPixels,beamPixels;

    private static VarHandle field(Class<?> owner,String name,Class<?> type) throws ReflectiveOperationException {
        return MethodHandles.privateLookupIn(owner,MethodHandles.lookup()).findVarHandle(owner,name,type);
    }
    public SavePointFX() {
        try {
            active=field(SMap.class,"hasSavePoint_800d5620",boolean.class);
            sprites=field(SMap.class,"savepointObj",Obj.class);
            pillar=field(SMap.class,"savePointModel_800d5eb0",Model124.class);
            phase=field(SMap.class,"_800f9ea0",int.class);
            batch=field(RenderEngine.class,"mainBatch",RenderBatch.class);
            object=field(QueuedModel.class,"obj",Obj.class);
            offset=field(QueuedModel.class,"uvOffset",Vector2f.class);
            EVENTS.register(this);
        } catch(ReflectiveOperationException | RuntimeException ex) {
            LOG.warn("SavePointFX unavailable on this build",ex);
        }
    }

    @EventListener public void render(RenderEvent event) {
        if(disabled || !(currentEngineState_8004dd04 instanceof SMap map) || !(boolean)active.get(map)
            || !(sprites.get(map) instanceof MeshObj glow) || glow.meshes.length!=1) return;
        try {
            var model=(Model124)pillar.get(map);
            var parts=model.modelParts_00;
            if(parts==null || parts.length!=1 || !(parts[0].tmd_08.getObj() instanceof MeshObj beam)
               || beam.meshes.length!=1) return;
            if(!(glow.meshes[0] instanceof Filter) || !(beam.meshes[0] instanceof Filter)) {
                install(glow,beam);
            }
            if(!(glow.meshes[0] instanceof Filter) || !(beam.meshes[0] instanceof Filter surface)) return;
            surface.advance(((int)phase.get(map)-1)&63);
            // The two intermediate trail samples use +8 texels in the PSX atlas.
            // Convert that offset only for the queued save-point draws.
            var queue=((RenderBatch)batch.get(RENDERER)).orthoPool;
            for(int i=0;i<queue.size();i++) {
                var item=queue.get(i);
                if(object.get(item)==glow && ((Vector2f)offset.get(item)).x==8) item.uvOffset(.25f,0);
            }
        } catch(IOException | RuntimeException e) {
            disabled=true;
            LOG.warn("SavePointFX disabled on incompatible data",e);
        }
    }

    private void install(MeshObj glow,MeshObj beam) throws IOException {
        if(!"Savepoint Blobs".equals(glow.name) || !"Savepoint part 0".equals(beam.name)
            || !matches(glow.meshes[0],true) || !matches(beam.meshes[0],false))
            throw new IOException("Unexpected save point material");
        if(beamPixels==null) {
            byte[] tim=source("savepoint",0x2272c0e1L);
            byte[] pool=source("800d8520",0xc7d14d85L);
            byte[] orb=source("savepoint_big_circle",0x4bc9a4e6L);
            byte[] dots=source("800d85e0",0xad2d5774L);
            lightPixels=makeLights(orb,dots);
            beamPixels=makeBeam(tim,pool);
        }
        if(!(beam.meshes[0] instanceof Filter)) beam.meshes[0]=new Filter(beam.meshes[0],beamPixels,false);
        if(!(glow.meshes[0] instanceof Filter)) glow.meshes[0]=new Filter(glow.meshes[0],lightPixels,true);
        LOG.info("SavePointFX active on field save point");
    }

    private static boolean matches(Mesh mesh,boolean sprites) {
        if(mesh instanceof Filter)return true;
        float[] v=mesh.vertices();
        if(!mesh.textured() || mesh.translucencyMode()!=Translucency.B_PLUS_F ||
           v.length!=(sprites?12:40)*VERTEX_SIZE)return false;
        for(int i=0;i<v.length;i+=VERTEX_SIZE) {
            if(v[i+9]!=63)return false;
            int palette=(int)v[i+10];
            if(sprites) {
                if(palette!=(i<8*VERTEX_SIZE?30334:30333))return false;
            } else if(palette!=30332 && palette!=30335)return false;
        }
        return true;
    }
    private static byte[] source(String name,long signature) throws IOException {
        byte[] bytes=Loader.loadFileSync("SUBMAP/"+name+".tim").getBytes();
        var check=new CRC32();
        check.update(bytes);
        if(check.getValue()!=signature)throw new IOException("Modified "+name+".tim");
        return bytes;
    }
    private static double channel(byte[] tim,int index,int c) {
        int p=20+index*2;
        return (((tim[p]&255)|(tim[p+1]<<8))>>c*5&31)/31.0;
    }
    private static int sample(byte[] tim,int x,int y) {
        return tim[64+24*(y&63)+x/2]>>((x&1)*4)&15;
    }
    private static double gauss(double x) {return exp(-x*x);}
    private static double smooth(double v) {
        double x=max(0,min(1,v));
        return x*x*(3-2*x);
    }
    private static byte rgb(double s) {return (byte)min(255,max(0,round(255*s)));}
    private static final int W=512,H=256;
    private static final double HALO=1.65;

    // Both glow layers sample the same 256x256 tile. The original head and trail
    // occupy separate 128px tiles with transparent gutters on every side.
    private static byte[] makeLights(byte[] orb,byte[] dots) {
        byte[] pixels=new byte[W*H*4];
        for(int y=0;y<H;y++)for(int x=0;x<W;x++) {
            int i=(y*W+x)*4;
            boolean halo=x<256,tip=x<384;
            double u=halo?(x+.5)/128-1:((x&127)+.5)/64-1;
            double v=(y+.5)/128-1;
            double r=hypot(u,v);
            double edge=smooth((1-r)*4);
            if(halo) {
                // Reconstruct the cyan -> white gradient in the source CLUT.
                double k=15.0*exp(-3.45*r*r)*edge;
                int a=min(14,(int)k);
                for(int c=0;c<3;c++)pixels[i+c]=rgb(edge*((1-k+a)*channel(orb,a,c)+(k-a)*channel(orb,a+1,c)));
            } else {
                double core=gauss(r/(tip?.197:.117));
                double bloom=gauss(r/(tip?.44:.32));
                double flare=tip ? gauss(u/.055)*gauss(v/.66)+gauss(u/.56)*gauss(v/.057):0;
                for(int c=0;c<3;c++)pixels[i+c]=rgb(edge*((.82*core+.20*flare)*channel(dots,0,c)+
                        (tip?.47:.33)*bloom*channel(dots,5,c)));
            }
            pixels[i+3]=(byte)255;
        }
        return pixels;
    }

    // Read the moving filaments in their original order and interpolate across
    // row 63 -> row 0. Only V wraps. The light pool has its own stationary UVs.
    private static byte[] makeBeam(byte[] tim,byte[] pool) {
        byte[] pixels=new byte[W*H*4];
        final int[] peaks={1,8,14,20,27};
        for(int y=0;y<H;y++) {
            double t=(y+.5)*64/H-.5;
            int row=(int)floor(t);
            double f=smooth(t-row);
            double[] power=new double[peaks.length];
            for(int k=0;k<peaks.length;k++) {
                double a=channel(tim,sample(tim,peaks[k],row),1);
                double b=channel(tim,sample(tim,peaks[k],row+1),1);
                power[k]=max(0,((1-f)*a+f*b-5./31)*31/18);
            }
            for(int x=0;x<W;x++) {
                int i=(y*W+x)*4;
                if(x>=256) {
                    double r=hypot((x-255.5)/128-1,(y+.5)/128-1);
                    double edge=smooth((1-r)*3.2);
                    double fill=.80*gauss(r/.54)+.26*gauss(r/.91);
                    for(int c=0;c<3;c++) pixels[i+c]=rgb(edge*fill*channel(pool,c==0?5:0,c));
                } else {
                    double u=((x&127)+.5)/128;
                    double edge=smooth(min(u,1-u)*5.0);
                    double diffuse=gauss((u-.5)/.34);
                    double filament=0,scatter=0;
                    for(int k=0;k<peaks.length;k++) {
                        if(peaks[k]/16!=x/128)continue;
                        double centre=.125+.75*(peaks[k]&15)/15;
                        double dx=u-centre-.011*sin(2*PI*t/64+2.4*k);
                        double p=power[k];
                        filament+=gauss(dx/.031)*(.08+.60*p*p);
                        scatter+=gauss(dx/.103)*(.055+.17*p);
                    }
                    double glow=.115*diffuse+scatter;
                    pixels[i]=rgb(edge*(.32*glow+.60*filament));
                    pixels[i+1]=rgb(edge*(.91*glow+.97*filament));
                    pixels[i+2]=rgb(edge*(glow+filament));
                }
                pixels[i+3]=(byte)255;
            }
        }
        return pixels;
    }

    private static final class Filter implements Mesh {
        private final Mesh base;
        private final Texture texture;
        private final float[] baseV;
        private int last=-1;
        Filter(Mesh mesh,byte[] pixels,boolean sprite) {
            base=mesh;
            var data=MemoryUtil.memAlloc(pixels.length);
            try {
                data.put(pixels).flip();
                texture=Texture.create(sprite?"SavePointFX lights":"SavePointFX column",b->{
                    b.data(data,W,H);
                    b.minFilter(true);b.magFilter(true);
                    b.wrapT(!sprite);b.wrapS(false);
                });
            } finally {MemoryUtil.memFree(data);}
            float[] v=mesh.vertices();
            baseV=new float[v.length/VERTEX_SIZE];
            for(int i=0;i<v.length;i+=VERTEX_SIZE) {
                float u=v[i+7],t=v[i+8];
                if(sprite) {
                    if(i<8*VERTEX_SIZE) {
                        // Add space for the outer falloff, around the same projected centre.
                        int corner=i-i%(4*VERTEX_SIZE)+3*VERTEX_SIZE;
                        for(int j=0;j<2;j++)v[i+j]=(float)(v[i+j]*HALO+v[corner+j]*(1-HALO)*.5);
                        v[i+7]=(u-160)/62;
                        v[i+8]=(t-64)/31;
                    } else {
                        // Particle positions are orbit samples. Pivot the 6x6 quad at the sample.
                        v[i]=(v[i]-3)*1.5f;v[i+1]=(v[i+1]-3)*1.5f;
                        v[i+7]=.5f+(u-176)/28;
                        v[i+8]=(t-48)/7;
                    }
                } else if(v[i+10]==30335) {
                    // Derive the footprint from local coordinates so adjacent faces
                    // use the same texel even where the old quadrants disagreed.
                    v[i+7]=.75f+v[i]/80;
                    v[i+8]=.5f+v[i+2]/40;
                } else {
                    v[i+7]=((u<144?0:1)+((int)u&15)/15f)*.25f;
                    baseV[i/VERTEX_SIZE]=v[i+8]=(t-32)/63;
                }
                v[i+9]=0x1a0;
            }
            mesh.update();
        }
        void advance(int row) {
            if(row==last)return;
            last=row;
            float[] v=base.vertices();
            for(int i=0;i<v.length;i+=VERTEX_SIZE)if(v[i+10]==30332)v[i+8]=baseV[i/VERTEX_SIZE]+row/64f;
            base.update();
        }
        public void draw(){texture.use(0);base.draw();}
        public void draw(int start,int count){texture.use(0);base.draw(start,count);}
        public void update(){base.update();}
        public void delete(){texture.delete();base.delete();}
        public float[] vertices(){return base.vertices();}
        public void attribute(int i,long off,int size,int stride){base.attribute(i,off,size,stride);}
        public boolean textured(){return base.textured();}
        public boolean translucent(){return base.translucent();}
        public Translucency translucencyMode(){return base.translucencyMode();}
    }
}

