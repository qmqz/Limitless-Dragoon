package seraphim.shadows;

import java.util.zip.CRC32;
import legend.core.renderer.BufferUsage;
import legend.core.renderer.Mesh;
import legend.core.renderer.Texture;
import legend.core.renderer.Translucency;
import legend.core.renderer.VertexOrder;
import legend.game.modding.events.submap.SubmapLoadEvent;
import legend.game.submap.RetailSubmap;
import legend.game.submap.SMap;
import legend.game.tmd.TmdMeshObj;
import legend.game.unpacker.Loader;
import org.apache.logging.log4j.LogManager;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;
import org.lwjgl.system.MemoryUtil;

import static legend.core.GameEngine.EVENTS;
import static legend.core.GameEngine.GPU;
import static legend.core.GameEngine.RENDERER;
import static legend.game.EngineStates.currentEngineState_8004dd04;
import static legend.game.Scus94491BpeSegment_800b.shadowModel_800bda10;
import static legend.game.tmd.TmdObjLoader.VERTEX_SIZE;

/** Filter the retail field shadow while retaining the game's placement and subtractive pass. */
@Mod(id="field_shadows",version="^3.0.0")
public final class FieldShadows {
    private static final int SIDE=256;
    private static final org.apache.logging.log4j.Logger LOG=LogManager.getLogger(FieldShadows.class);

    public FieldShadows() {
        EVENTS.register(this);
    }

    @EventListener public void loaded(SubmapLoadEvent event) {
        if (!(event.getSubmap() instanceof RetailSubmap)) return;
        try {
            var parts=shadowModel_800bda10.modelParts_00;
            if(parts==null || parts.length!=1) return;
            var table=parts[0].tmd_08;
            if(!"Shadow obj 0".equals(table.name) || table.n_vert_04!=7 || table.n_primitive_14!=6 ||
                    !(table.getObj() instanceof TmdMeshObj obj) || obj.meshes.length!=1) return;
            Mesh source=obj.meshes[0];
            if(source instanceof Filtered || !source.textured() || source.translucencyMode()!=Translucency.B_MINUS_F ||
                    source.vertices().length!=18*VERTEX_SIZE || VERTEX_SIZE!=16) return;
            float[] vertices=source.vertices().clone();
            for(int i=0;i<vertices.length;i+=VERTEX_SIZE) {
                if(vertices[i+9]!=0x005f || vertices[i+10]!=0x743c || vertices[i+15]!=14) return;
                // The old UVs round in different directions on the six wedges.
                // Use one centred projection, including identical UVs along every shared edge.
                vertices[i+7]=0.5f+vertices[i]/4000f;
                vertices[i+8]=0.5f-vertices[i+2]/4000f;
                vertices[i+9]=0x1c0; // Direct texture with the same B-F blend bits
            }
            verified("shadow.ctmd",0xc8e69ec4L);
            var normal=verified("shadow.tim",0x6c9f3fddL);
            var alternate=verified("SUBMAP/darker_shadow.tim",0x571103c3L);
            obj.meshes[0]=new Filtered(source,vertices,normal,alternate);
            LOG.info("FieldShadows v01 attached to the retail shadow, both original palettes available");
        } catch(RuntimeException ex) {
            LOG.warn("FieldShadows retained the original shadow",ex);
        }
    }

    private static byte[] verified(String path,long signature) {
        byte[] bytes=Loader.loadFileSync(path).getBytes();
        CRC32 crc=new CRC32();
        crc.update(bytes);
        if(crc.getValue()!=signature) throw new IllegalArgumentException("Unrecognised "+path);
        return bytes;
    }

    private static int word(byte[] tim,int pos) {
        return (tim[pos]&255) | ((tim[pos+1]&255)<<8);
    }

    // Preserve each palette's actual shadow density. Index 15 in darker_shadow.tim
    // is an unused coloured entry and must never enter the filtered ramp.
    private static Texture resample(byte[] tim) {
        double[] radius=new double[576],density=new double[576];
        for(int p=0;p<576;p++) {
            int index=(tim[64+p/2]>>((p&1)*4))&15;
            density[p]=(word(tim,20+index*2)&31)*255.0/31.0;
            radius[p]=Math.hypot(p%24-11.5,p/24-11.5);
        }
        // Fit the falloff in concentric rings. This suppresses the old terrace
        // pattern without smearing the paving, and removes rotation-dependent wobble.
        double[] profile=new double[256];
        for(int i=0;i<profile.length;i++) {
            double r=i*12.0/255, sum=0, total=0;
            for(int p=0;p<576;p++) {
                double delta=(r-radius[p])/1.05;
                double weight=Math.exp(-0.5*delta*delta);
                sum+=weight*density[p];
                total+=weight;
            }
            // Roll the final penumbra down to zero before the hexagon's apothem.
            double t=Math.clamp((11-r)/2.5,0,1);
            profile[i]=sum/total*t*t*(3-2*t);
        }
        var data=MemoryUtil.memAlloc(SIDE*SIDE*4);
        try {
            for(int y=0;y<SIDE;y++) for(int x=0;x<SIDE;x++) {
                // Equal-area scale for the 4000 x 3464 local-space source footprint.
                double r=Math.hypot(x+0.5-SIDE/2,y+0.5-SIDE/2)*510/SIDE*Math.sqrt(4000.0/3464);
                int a=(int)r;
                int value=a>=255?0:(int)Math.round(profile[a]+(r-a)*(profile[a+1]-profile[a]));
                data.put((byte)value).put((byte)value).put((byte)value).put((byte)(value>0?255:0));
            }
            data.flip();
            Texture result=Texture.create("FieldShadows",b->{
                b.data(data,SIDE,SIDE);
                b.minFilter(true);
                b.magFilter(true);
            });
            // The global shadow model is reused across scene and engine transitions.
            result.persistent=true;
            return result;
        } finally {
            MemoryUtil.memFree(data);
        }
    }

    private static final class Filtered implements Mesh {
        final Mesh source;
        final byte[] normal,alternate;
        private Mesh shadow;
        private Texture primary,secondary;

        Filtered(Mesh source,float[] v,byte[] normal,byte[] alternate) {
            this.source=source;
            this.normal=normal;
            this.alternate=alternate;
            try {
                // Match TmdObjLoader's clockwise triangle order. Adjacency is unused for triangles.
                int[] indices=new int[36];
                for(int k=0;k<18;k++) {
                    int pos=k/3*3+2-k%3;
                    indices[2*k]=indices[2*k+1]=pos;
                }
                shadow=RENDERER.api().makeMesh("FieldShadows",VertexOrder.TRIANGLES_ADJACENCY,v,indices,
                        true,true,Translucency.B_MINUS_F,BufferUsage.STATIC);
                int[] sizes={4,3,2,1,1,4,1};
                for(int i=0,offset=0;i<sizes.length;offset+=sizes[i++]) shadow.attribute(i,offset,sizes[i],VERTEX_SIZE);
                primary=resample(normal);
                secondary=resample(alternate);
            } catch(RuntimeException ex) {
                dispose();
                throw ex;
            }
        }

        private static boolean active(byte[] tim) {
            for(int i=0;i<16;i++) if((GPU.getPixel15(960+i,464)&65535)!=word(tim,20+i*2)) return false;
            return true;
        }

        private Mesh select() {
            // Combat also uses this object. Leave its mesh and original VRAM route intact.
            if(currentEngineState_8004dd04 instanceof SMap) {
                Texture t=active(normal)?primary:active(alternate)?secondary:null;
                if(t!=null) {
                    t.use(0);
                    return shadow;
                }
            }
            return source;
        }

        private void dispose() {
            if(shadow!=null) shadow.delete();
            if(primary!=null) primary.delete();
            if(secondary!=null) secondary.delete();
        }

        public void delete(){dispose();source.delete();}
        public void update(){source.update();}
        public void draw(){select().draw();}
        public void draw(int start,int count){select().draw(start,count);}
        public void attribute(int i,long offset,int size,int stride){source.attribute(i,offset,size,stride);}
        public float[] vertices(){return source.vertices();}
        public boolean textured(){return true;}
        public boolean translucent(){return true;}
        public Translucency translucencyMode(){return source.translucencyMode();}
    }
}
