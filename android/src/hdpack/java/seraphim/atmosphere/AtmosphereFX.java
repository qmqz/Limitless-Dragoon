package seraphim.atmosphere;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.zip.CRC32;
import legend.core.GameEngine;
import legend.core.renderer.*;
import legend.game.modding.events.RenderEvent;
import legend.game.modding.events.submap.SubmapLoadEvent;
import legend.game.submap.*;
import legend.game.tim.Tim;
import legend.game.tmd.TmdMeshObj;
import legend.game.types.Model124;
import legend.game.unpacker.Loader;
import org.apache.logging.log4j.LogManager;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;
import org.lwjgl.system.MemoryUtil;
import static legend.core.GameEngine.GPU;
import static legend.game.EngineStates.currentEngineState_8004dd04;
import static legend.game.Graphics.vsyncMode_8007a3b8;
import static legend.game.tmd.TmdObjLoader.VERTEX_SIZE;

/** Field-only sampling. The retail controller still emits, moves and retires every particle. */
@Mod(id="atmosphere_fx",version="^3.0.0")
public final class AtmosphereFX {
    static final org.apache.logging.log4j.Logger LOG=LogManager.getLogger(AtmosphereFX.class);
    private static final int W=512,H=448;
    record Route(int file,int primitives,long tim,long tmd,int mask){}
    final Map<Integer,Route> routes=new HashMap<>();
    private Field plume,cloud,snow,attached,particle,dust,steps,ortho,model,pxls;
    private boolean sprites=true,pending035,pendingMixed;
    private byte[] curl;
    private final Map<String,Boolean> known=new HashMap<>();
    private static Field field(Class<?> c,String name)throws ReflectiveOperationException{
        var f=c.getDeclaredField(name);f.setAccessible(true);return f;
    }
    private static byte[] data(String name,int size)throws IOException{
        try(var stream=AtmosphereFX.class.getResourceAsStream(name)){
            if(stream==null)throw new IOException(name);
            byte[] b=stream.readAllBytes();
            if(b.length!=size)throw new IOException("Invalid data "+name);
            return b;
        }
    }
    private static long crc(byte[] data){
        CRC32 z=new CRC32();z.update(data);return z.getValue();
    }
    private boolean known(String file,long checksum){
        return known.computeIfAbsent(file,key->crc(Loader.loadFileSync(key).getBytes())==checksum);
    }
    public AtmosphereFX(){
        try(var in=new Scanner(AtmosphereFX.class.getResourceAsStream("routes.txt"))){
            if(VERTEX_SIZE!=16)return;
            while(in.hasNextInt())routes.put(in.nextInt(),new Route(in.nextInt(),in.nextInt(),in.nextLong(),in.nextLong(),in.nextInt()));
            curl=data("curl.raw",W*H*2);
            model=field(RetailSubmap.class,"submapModel_800d4bf8");
            pxls=field(RetailSubmap.class,"pxls");
            plume=field(SMap.class,"smokePlumeEffect_800d5fd8");
            cloud=field(SMap.class,"smokeCloudEffect_800d4f50");
            snow=field(SMap.class,"snow_800d4bd8");
            attached=field(SMap.class,"attachedSobjEffect");
            particle=field(SmokeParticleEffect.class,"particle");
            dust=field(AttachedSobjEffect.class,"tmdDust");
            steps=field(AttachedSobjEffect.class,"footprints");
            ortho=field(AttachedSobjEffect.class,"quadDust");
            GameEngine.EVENTS.register(this);
        }catch(Exception e){LOG.warn("AtmosphereFX unavailable for this engine",e);}
    }
    @EventListener public void load(SubmapLoadEvent e){
        pending035=false;pendingMixed=false;
        if(!(e.getSubmap() instanceof RetailSubmap map))return;
        var r=routes.get(map.cut);
        if(r==null)return;
        if(r.mask!=3){ pendingMixed=true;return; }
        overlay(map,r);
    }
    private void overlay(RetailSubmap map,Route r){
        try{
            var m=(Model124)model.get(map);
            if(m.modelParts_00.length!=1 || m.modelParts_00[0].tmd_08.n_primitive_14!=r.primitives ||
              !(m.modelParts_00[0].tmd_08.getObj() instanceof TmdMeshObj obj) || obj.meshes.length!=1)return;
            var mesh=obj.meshes[0];
            if(!mesh.textured() || mesh.translucencyMode()!=Translucency.B_PLUS_F || mesh instanceof Layer)return;
            var tim=Loader.loadFileSync("SECT/DRGN0.BIN/"+(r.file+1)+"/0").getBytes();
            if(crc(tim)!=r.tim || !known("SECT/DRGN0.BIN/"+r.file+"/0",r.tmd))return;
            float[] v=mesh.vertices();
            for(int i=0;i<v.length;i+=16)if(v[i+7]<192 || v[i+7]>255 || v[i+8]<0 || v[i+8]>111 ||
                ((int)v[i+9]&0x1e0)!=0x20 || ((int)v[i+10]>>6)!=368+((int)v[i+8])/56)return;
            obj.meshes[0]=new Strip(mesh,m,tim,curl,r.mask);
            LOG.info("AtmosphereFX cut {} bound original additive strips",map.cut);
            if(map.cut==35 && map.objects.size()>5 && map.objects.get(4).model==map.objects.get(5).model){
                var sheets=(List<?>)pxls.get(map);
                pending035=sheets.size()>5 && sheets.get(5) instanceof Tim sheet && crc(sheet.getData().getBytes())==2497951216L;
            }
        } catch(Exception ex){LOG.warn("AtmosphereFX kept original overlay "+map.cut,ex);}
    }
    private void isolatedFlame(SMap state){
        pending035=false;
        var owner=state.sobjs_800c6880[4];
        var actor=state.sobjs_800c6880[5];
        if(owner==null || actor==null || actor.renderer_08==null)return;
        var original=actor.renderer_08;
        actor.setRenderer((s,o)->{
            var m=o.model_00;
            var p=m.coord2_14.coord.transfer;
            // Only the stalled, unlit duplicate suspended over the bowl. The base
            // fire and smoke are already rendered at the correct height by the TMD.
            if(!o.hidden_128 && owner.innerStruct_00.hidden_128 && m.shadowType_cc==1 &&
               !o.ambientColourEnabled_1c8 && m.modelParts_00.length==1 &&
               p.x==-576 && p.y==-72 && p.z==196 && owner.innerStruct_00.model_00.usArr_ac[0]==0){
                long mask=m.partInvisible_f4;
                int shadow=m.shadowType_cc;
                try{m.partInvisible_f4=mask|1L;m.shadowType_cc=0;original.accept(s,o);}
                finally{m.partInvisible_f4=mask;m.shadowType_cc=shadow;}
            }else original.accept(s,o);
        });
    }
    @EventListener public void frame(RenderEvent e){
        if(!(currentEngineState_8004dd04 instanceof SMap state) || !(state.submap instanceof RetailSubmap map) ||
           state.smapLoadingStage_800cb430!=SubmapState.RENDER_SUBMAP_12 && state.smapLoadingStage_800cb430!=SubmapState.WAIT_FOR_FADE_IN)return;
        // Mixed meshes must be attached after WaterFX has inspected the PSX UVs.
        if(pendingMixed && routes.containsKey(map.cut)){pendingMixed=false;overlay(map,routes.get(map.cut));}
        if(map.cut==35 && pending035) isolatedFlame(state);
        if(!sprites)return;
        try{
            var effects=attached.get(state);
            sprite((MeshObj)particle.get(plume.get(state)),"plume",64,32,32,30397);
            sprite((MeshObj)particle.get(cloud.get(state)),"cloud",64,64,32,29820);
            var flakes=(SnowEffect)snow.get(state);
            if(flakes!=null)sprite(flakes.particle,"snow",0,64,24,29756);
            sprite((MeshObj)dust.get(effects),"dust",64,0,31,29820);
            sprite((MeshObj)ortho.get(effects),"dust",64,0,32,29820);
            sprite((MeshObj)steps.get(effects),"prints",96,0,16,30270);
        }catch(Exception ex){sprites=false;LOG.warn("AtmosphereFX stopped attaching field particles",ex);}
    }
    private void sprite(MeshObj obj,String key,int x,int y,int span,int clut) throws IOException{
        if(obj==null || obj.meshes.length!=1 || obj.meshes[0] instanceof Layer)return;
        Mesh src=obj.meshes[0];
        boolean marks=key.equals("prints"),shadow=marks||key.equals("snow");
        float[] v=src.vertices();
        int vertices=marks || span==31?12:4;
        if(!src.textured() || v.length!=vertices*16 ||
            src.translucencyMode()!=(marks?Translucency.B_MINUS_F:Translucency.B_PLUS_F))return;
        float[] updated=v.clone();
        for(int j=0;j<vertices;j++){
            int i=j*16;
            int page=marks?j/4:0;
            int u0=page==2?0:x+16*page,v0=page==2?64:y;
            int w=page==2?24:span,h=marks&&page!=2?32:w;
            float u=(v[i+7]-u0)/w,s=(v[i+8]-v0)/h;
            if(v[i+9]!=(marks?95:63)||v[i+10]!=(page==2?29756:clut)||u<0||u>1||s<0||s>1)return;
            updated[i+7]=(page*256+.5f+255*u)/(marks?768:256);
            updated[i+8]=(.5f+255*s)/256;
            updated[i+9]=((int)v[i+9]&0x60)|0x180;
        }
        if(shadow && (!known("shadow.tim",0x6c9f3fddL)||!known("SUBMAP/darker_shadow.tim",0x571103c3L)))return;
        boolean valid=switch(key){
            case "prints" -> known("SUBMAP/left_foot.tim",0x9a8365f4L)&&known("SUBMAP/right_foot.tim",0x8702fe1dL);
            case "plume" -> known("SUBMAP/smoke_1.tim",0x1213e7faL);
            case "cloud" -> known("SUBMAP/smoke_2.tim",0xb5b1887eL)&&known("SUBMAP/dust.tim",0x464dcb2aL);
            case "dust" -> known("SUBMAP/dust.tim",0x464dcb2aL);
            default -> true;
        };
        if(!valid)return;
        obj.meshes[0]=new Sprite(src,updated,key,shadow,marks?768:256);
        LOG.info("AtmosphereFX attached {} / {} vertices",key,vertices);
    }

    private static Texture make(String key,ByteBuffer b,int width,int height,boolean repeat){
        return Texture.create("Field "+key,t->{
            t.data(b,width,height); t.wrapT(repeat);t.wrapS(false);
            t.minFilter(true);t.magFilter(true);
        });
    }
    private abstract static class Layer implements Mesh{
        final Mesh mesh;
        Texture texture,alt;
        Layer(Mesh m){mesh=m;}
        abstract void bind();
        public void draw(){bind();mesh.draw();}
        public void draw(int start,int count){bind();mesh.draw(start,count);}
        public void update(){mesh.update();}
        public void delete(){if(texture!=null)texture.delete();if(alt!=null)alt.delete();mesh.delete();}
        public void attribute(int i,long a,int n,int s){mesh.attribute(i,a,n,s);}
        public float[] vertices(){return mesh.vertices();}
        public boolean textured(){return mesh.textured();}
        public boolean translucent(){return mesh.translucent();}
        public Translucency translucencyMode(){return mesh.translucencyMode();}
    }
    private static final class Sprite extends Layer{
        private static final boolean TRACE=Boolean.getBoolean("field.smoke");
        final String name;
        boolean first=true;
        Sprite(Mesh mesh,float[] v,String key,boolean shadow,int width)throws IOException{
            super(mesh);
            name=key;
            var data=MemoryUtil.memAlloc(width*256*4);
            try{
                if(shadow){
                    data.put(data(key+"1.rgba",data.capacity())).flip();
                    alt=make(key,data,width,256,false);
                    data.clear();
                }
                data.put(data(key+(shadow?"0":"")+".rgba",data.capacity())).flip();
                texture=make(key,data,width,256,false);
                System.arraycopy(v,0,mesh.vertices(),0,v.length);
                mesh.update();
            }catch(IOException|RuntimeException ex){
                // The source mesh still belongs to the original object if attachment fails.
                if(texture!=null)texture.delete();
                if(alt!=null)alt.delete();
                throw ex;
            }finally{MemoryUtil.memFree(data);}
        }
        void bind(){
            if(TRACE && first){
                first=false; LOG.info("AtmosphereFX drew {} with {} vertices",name,mesh.vertices().length/16);
            }
            (alt!=null && (GPU.getPixel15(962,464)&65535)==32768?alt:texture).use(0);
        }
    }
    /** Route whole additive atmospheric overlays only. No water or mixed material passes. */
    private static final class Strip extends Layer{
        final Model124 clock;
        final int[] speed={0,0},channel={-1,-1},tile={0,1};
        final double[] phase={0,0};
        final int columns,mask;
        final float[] source;
        int last=-1;
        Strip(Mesh mesh,Model124 m,byte[] tim,byte[] curl,int mask)throws IOException{
            super(mesh);
            clock=m;this.mask=mask;
            source=mesh.vertices().clone();
            for(int k=0;k<m.animationMetrics_d0.length;k++){
                var v=m.animationMetrics_d0[k];
                if(!m.animateTextures_ec[k] || v==null || v.length<7 || v[1]!=0 || v[3]!=64 || v[4]!=56 || v[5]!=0 || (v[2]!=0 && v[2]!=56))continue;
                int slot=v[2]/56;
                speed[slot]=v[6];channel[slot]=k;
            }
            for(int i=8;i<source.length;i+=16)if(speed[(int)source[i]/56]<=0)throw new IOException("Unknown scroll");
            var clut=m.clutAnimations_a4;
            boolean dynamic=false;
            if(clut!=null)for(int j=0;j<4;j++)dynamic|=clut.used_04[j];
            columns=dynamic?8:2;
            var data=MemoryUtil.memAlloc(W*H*columns*4);
            try{
                for(int k=0;k<columns;k++){
                    int src=k;
                    if(k>=2){
                        src=-1;
                        for(int j=0;j<4;j++)if(clut.used_04[j]){
                            var stream=clut.clutAnimation_20[j].dataStream_04;
                            for(int a=0;a+1<stream.length && stream[a]>=0;a+=2){
                                if(stream[a]==k){
                                    int row=clut.clutIndex_18[j];
                                    if(row<0||row>1||src!=-1&&src!=row)throw new IOException("Unexpected palette");
                                    src=row;
                                }
                            }
                        }
                        if(src==-1)src=0;
                    }
                    surface(tim,curl,src,k,data);
                }
                texture=make("air",data,W*columns,H,true);
            }finally{MemoryUtil.memFree(data);}
        }
        void surface(byte[] tim,byte[] curl,int strip,int row,ByteBuffer dest){
            float[][] rgb=new float[3][16];
            for(int p=0;p<16;p++){
                int a=20+3584+32*row+2*p;
                int col=(tim[a]&255)|((tim[a+1]&255)<<8);
                for(int q=0;q<3;q++)rgb[q][p]=((col>>5*q)&31)*(255f/31);
            }
            int[] lut=new int[64*56];
            for(int i=0;i<lut.length;i++)lut[i]=tim[20+strip*1792+i/2]>>(4*(i&1))&15;
            for(int y=0;y<H;y++){
                int at=(y*columns+row)*W*4;
                for(int x=0;x<W;x++){
                    int c=2*(y*W+x);
                    float u=Math.max(0,Math.min(62.9999f,x*63f/(W-1)+curl[c]/70f));
                    float v=(y+.5f)/8-.5f+curl[c+1]/61f+56;
                    int i=(int)u,j=(int)v; float sx=u-i,sy=v-j;
                    int a=j%56*64+i, b=(j+1)%56*64+i;
                    int alpha=0;
                    for(int q=0;q<3;q++){
                        float[] pal=rgb[q];
                        float p0=pal[lut[a]]*(1-sx)+pal[lut[a+1]]*sx;
                        float p1=pal[lut[b]]*(1-sx)+pal[lut[b+1]]*sx;
                        int intensity=Math.round((1-sy)*p0+sy*p1);
                        dest.put(at++,(byte)intensity);
                        alpha|=intensity;
                    }
                    dest.put(at++,(byte)(alpha==0?0:255));
                }
            }
        }
        void bind(){
            int stamp=clock.currentKeyframe_94*65536+clock.subFrameIndex;
            if(last!=stamp){
                int frames=Math.max(1,Math.round((4/Math.max(1,vsyncMode_8007a3b8))*clock.interpolationScale));
                for(int k=0;k<2;k++)if(channel[k]>=0 && clock.animateTextures_ec[channel[k]] && !(last<0&&stamp==0)){
                    double rate=speed[k]<16?1d/speed[k]:speed[k]/16d;
                    phase[k]=(phase[k]+rate*Math.min(1,2d/frames))%56;
                }
                var clut=clock.clutAnimations_a4;
                if(columns>2)for(int j=0;j<4;j++)if(clut.used_04[j]){
                    int k=clut.clutIndex_18[j],p=clut.clutAnimation_20[j].dataStream_04[clut.dataIndex_08[j]*2];
                    if(k>=0 && k<2 && p>=2 && p<columns)tile[k]=p;
                }
                float[] v=mesh.vertices();
                for(int i=0;i<v.length;i+=16){
                    int strip=(int)source[i+8]/56;
                    if((mask&(1<<strip))==0) continue;
                    v[i+7]=(tile[strip]+(.5f+(source[i+7]-192f)/63f*(W-1))/W)/columns;
                    v[i+8]=(source[i+8]-56*strip+.5f-(float)phase[strip])/56;
                    v[i+9]=0x1a0;
                }
                mesh.update();last=stamp;
            }
            texture.use(0);
        }
    }
}
