package seraphim.endiness;
import seraphim.pixel.Art;

import legend.core.GameEngine;
import legend.core.gpu.Gpu;
import legend.core.gpu.GpuCommand;
import legend.core.renderer.*;
import legend.game.modding.events.RenderEvent;
import legend.game.tmd.TmdObjLoader;
import legend.game.wmap.WMap;
import legend.game.wmap.WmapStatics;
import legend.lodmod.characters.*;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;
import org.lwjgl.opengles.*;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import seraphim.pixel.Art.Access;
import java.util.*;

import static legend.core.GameEngine.GPU;
import static legend.core.GameEngine.RENDERER;
import static legend.game.EngineStates.currentEngineState_8004dd04;
import static legend.game.Scus94491BpeSegment_800b.gameState_800babc8;

/** Apply registered materials and matching render meshes to SC world draws.
 * Map simulation, water, palettes, movement and animation remain in SC. */
@Mod(id="endiness_scenery",version="^3.0.0")
public final class EndinessScenery {
    private static final Logger LOG=LogManager.getLogger(EndinessScenery.class);
    private static final int STRIDE=TmdObjLoader.VERTEX_SIZE;
    private static final boolean TRACE=Boolean.getBoolean("endiness.trace");
    private final Map<String,Texture> textures=new HashMap<>();
    private final Set<String> failed=new HashSet<>();
    private final Map<MeshObj,Material> converted=new WeakHashMap<>();
    private Access batch,object;
    private WMap scene;
    private int continent=-1;
    private String prefix,thumbnail,leader;
    private enum Sheet { RAIL, TERRAIN, PROPS, PLAYER, SHIP, COOLON, SPHERE, MAP, THUMB }
    // DRGN0/5705..5712 have separate object tables. All eight rims have 80 quads.
    private static final int[] RAIL_PART={4,9,14,9,8,5,5,1};
    private record Material(Sheet sheet,String name) {}

    public EndinessScenery() {
        try {
            batch=new Access(RenderEngine.class,"mainBatch",RenderBatch.class);
            object=new Access(QueuedModel.class,"obj",Obj.class);
            GameEngine.EVENTS.register(this);
        } catch(ReflectiveOperationException | RuntimeException ex) {
            LOG.warn("Unsupported world renderer, retaining original textures",ex);
        }
    }

    @EventListener public void render(RenderEvent event) {
        WMap active=currentEngineState_8004dd04 instanceof WMap map?map:null;
        int region=active==null||active.mapState_800c6798.continent_00==null?-1:active.mapState_800c6798.continent_00.continentNum;
        if(active!=scene || region!=continent) {
            textures.values().forEach(Texture::delete);
            textures.clear();
            failed.clear();
            if(active!=scene)converted.clear();
            sphere=null;
            scene=active;
            continent=region;
            prefix="Map model DRGN0/"+(5705+region)+" obj ";
            leader=thumbnail=null;
        }
        if(scene==null || region<0 || region>7)return;
        var queue=(RenderBatch)batch.get(RENDERER);
        for(int i=0;i<queue.modelPool.size();i++)bind(queue.modelPool.get(i),false);
        // WMap.overlayTick queues location pictures after RenderEvent.
        // GPU.endFrame runs these commands before SC draws the batch.
        GPU.queueCommand(0,overlays);
    }

    private final GpuCommand overlays=new GpuCommand() {
        @Override public void render(Gpu gpu) {
            if(scene==null||scene!=currentEngineState_8004dd04)return;
            var queue=(RenderBatch)batch.get(RENDERER);
            for(int i=0;i<queue.orthoPool.size();i++)bind(queue.orthoPool.get(i),true);
        }
    };

    private void release(String key) {
        if(key!=null) {
            var old=textures.remove(key);
            if(old!=null)old.delete();
        }
    }

    private void bind(QueuedModel<?,?> q,boolean ortho) {
        if(!(object.get(q) instanceof MeshObj obj) || !obj.hasTexture())return;
        var material=converted.get(obj);
        if(material==null) {
            material=identify(obj,ortho);
            if(material==null)return;
        }
        if(failed.contains(material.name))return;
        try {
            var texture=textures.get(material.name);
            if(texture==null) {
                texture=load(material.name);
                textures.put(material.name,texture);
                if(material.sheet==Sheet.THUMB) {
                    release(thumbnail); thumbnail=material.name;
                } else if(material.sheet==Sheet.PLAYER) {
                    release(leader); leader=material.name;
                }
            }
            if(!converted.containsKey(obj)) {
                // Check all layers before editing any. Other mods can supply
                // their own PNGs in place of one or more model parts.
                if(!remap(obj,material,false))return;
                remap(obj,material,true);
                if(obj.name.startsWith(prefix) && (material.sheet==Sheet.TERRAIN || material.sheet==Sheet.PROPS))
                    refine(obj);
                if(material.sheet==Sheet.TERRAIN)inset(obj,texture);
                converted.put(obj,material);
                if(TRACE)LOG.info("Bound {} to {}",material.name,obj.name);
            }
            if(material.sheet==Sheet.SPHERE)scrollSphere(obj);
            q.texture(texture);
        } catch(IOException | RuntimeException ex) {
            if(failed.add(material.name))LOG.warn("World material unavailable = {}",material.name,ex);
        }
    }

    private static final int[] ATTR={4,3,2,1,1,4,1};
    // The loader owns the MeshObj and releases its layers with the map.
    // Replace the render buffer only, preserving layer order and all draw flags.
    private void refine(MeshObj obj) {
        String part=obj.name.substring(prefix.length());
        for(int layer=0;layer<obj.meshes.length;layer++) {
            String path="relief/"+continent+"/"+part+"_"+layer+".bin";
            try(var stream=Art.open(EndinessScenery.class,"EndinessScenery",path)) {
                if(stream==null)continue;
                var old=obj.meshes[layer];
                var buf=java.nio.ByteBuffer.wrap(stream.readAllBytes()).order(java.nio.ByteOrder.LITTLE_ENDIAN);
                if(buf.getInt()!=0x354d5745 || buf.getInt()!=Arrays.hashCode(old.vertices())) {
                    LOG.warn("Retained different source mesh {}",path);
                    continue;
                }
                int nv=buf.getInt(),nt=buf.getInt();
                if(nv<3 || nt<1 || nv>1000000 || nt>1000000 || buf.remaining()!=4*(nv*STRIDE+nt*3))
                    throw new IOException("invalid mesh size");
                float[] vertices=new float[nv*STRIDE];
                buf.asFloatBuffer().get(vertices);
                buf.position(buf.position()+vertices.length*4);
                // SC uses GL_TRIANGLES_ADJACENCY. These are independent triangles
                // with the old quad cull flag cleared at export.
                int[] indices=new int[nt*6];
                for(int i=0;i<indices.length;i+=2) {
                    int id=buf.getInt();
                    if(id<0||id>=nv)throw new IOException("invalid vertex index");
                    indices[i]=indices[i+1]=id;
                }
                Mesh replacement=RENDERER.api().makeMesh(obj.name+" relief "+layer,VertexOrder.TRIANGLES_ADJACENCY,
                    vertices,indices,old.textured(),old.translucent(),old.translucencyMode(),BufferUsage.STATIC);
                try {
                    for(int i=0,at=0;i<ATTR.length;at+=ATTR[i++])replacement.attribute(i,at,ATTR[i],STRIDE);
                } catch(RuntimeException ex) {
                    replacement.delete();
                    throw ex;
                }
                obj.meshes[layer]=replacement;
                old.delete();
                if(TRACE)LOG.info("Relief {} vertices {} triangles {}",path,nv,nt);
            } catch(IOException | RuntimeException ex) {
                LOG.warn("World geometry unavailable = {}",path,ex);
            }
        }
    }

    private Material identify(MeshObj obj,boolean ortho) {
        String name=obj.name;
        if(ortho) {
            if(name.equals("World Map Background MCQ"))return new Material(Sheet.MAP,"5696");
            if(!name.equals("PopupThumbnail"))return null;
            int location=scene.mapState_800c6798.locationIndex_10;
            if(location<0||location>=WmapStatics.locations_800f0e34.length)return null;
            int place=WmapStatics.locations_800f0e34[location].placeIndex_02;
            if(place<0||place>=WmapStatics.places_800f0234.length)return null;
            int file=WmapStatics.places_800f0234[place].fileIndex_04;
            return file>=0&&file<40?new Material(Sheet.THUMB,Integer.toString(5655+file)):null;
        }
        if(name.startsWith(prefix)) {
            // Part 0 is the animated ocean, reserved for WorldFX.
            if(name.endsWith(" obj 0"))return null;
            if((continent==1 && name.equals(prefix+"7")) || (continent==0 && name.equals(prefix+"3")))
                return new Material(Sheet.PROPS,"north-grove");
            if(name.equals(prefix+RAIL_PART[continent]))return new Material(Sheet.RAIL,"walnut");
            for(var mesh:obj.meshes) {
                var v=mesh.vertices();
                for(int j=0;j+STRIDE<=v.length;j+=STRIDE) {
                    if(((int)v[j+15]&2)==0)continue;
                    return switch((int)v[j+9]>>>7&3) {
                        case 0 -> new Material(Sheet.PROPS,"props-"+continent);
                        case 1 -> new Material(Sheet.TERRAIN,"terrain-"+continent);
                        default -> null;
                    };
                }
            }
        }
        // WMap initializes all four models with TmdObjLoader.fromModel.
        // A lazily recreated part instead carries its original container name.
        if(name.startsWith("WmapEntityModel (index 1) part ")||name.startsWith("DRGN0/5715 obj "))return new Material(Sheet.SHIP,"avatar-1");
        if(name.startsWith("WmapEntityModel (index 2) part ")||name.startsWith("DRGN0/5716 obj "))return new Material(Sheet.COOLON,"avatar-2");
        if(name.startsWith("WmapEntityModel (index 3) part ")||name.startsWith("DRGN0/5717 obj "))return new Material(Sheet.SPHERE,"avatar-3");
        if(!name.startsWith("WmapEntityModel (index 0) part ")&&!name.startsWith("Player model obj "))return null;
        var first=gameState_800babc8.getCharacterBySlot(0);
        if(first==null)return null;
        String actor=switch(first.template) {
            case AlbertTemplate a -> "albert";
            case HaschelTemplate h -> "haschel";
            case KongolTemplate k -> "kongol";
            case LavitzTemplate l -> "lavitz";
            case MeruTemplate m -> "meru";
            case MirandaTemplate m -> "miranda";
            case RoseTemplate r -> "rose";
            case ShanaTemplate s -> "shana";
            default -> null; // preserve GlobalDart and custom party members
        };
        return actor==null?null:new Material(Sheet.PLAYER,"leader-"+actor);
    }

    private boolean remap(MeshObj obj,Material material,boolean commit) {
        boolean any=false;
        for(var mesh:obj.meshes) {
            float[] v=mesh.vertices();
            if(v.length%STRIDE!=0)return false;
            boolean changed=false;
            for(int j=0;j<v.length;j+=STRIDE) {
                if(((int)v[j+15]&2)==0)continue;
                int page=(int)v[j+9],clut=(int)v[j+10],bpp=(page>>>7)&3;
                if(bpp!=((material.sheet==Sheet.TERRAIN||material.sheet==Sheet.THUMB)?1:0))return false;
                float u=v[j+7],y=v[j+8],w=64,h=112,mid=.5f;
                switch(material.sheet) {
                    case MAP -> {
                        if(v.length!=320*4*STRIDE)return false;
                        u=v[j];y=v[j+1];w=320;h=256;mid=0;
                    }
                    case THUMB -> {
                        if(clut!=32560 || (page&31)!=23)return false;
                        w=120;h=90;mid=0;
                    }
                    case TERRAIN -> {
                        // Fold the 1024 x 256 source surface between two
                        // complete columns of 128px TIMs for 4K hardware.
                        u+=((page&15)-8)*128;
                        if(u>=512){u-=512;y+=256;}
                        // At a shared edge the authored UVs are 127 and 0.
                        // Meet at the facing HD texel centres. Sampling the
                        // middle of each PSX texel would skip seven HD pixels.
                        u=terrainUv(u);
                        y=terrainUv(y);
                        mid=0;
                        w=h=512;
                    }
                    case RAIL -> {
                        int palette=switch(continent){case 0,4,6 -> 31094;default -> 31615;};
                        if(v.length!=80*4*STRIDE || (clut!=palette && clut!=palette+64))return false;
                        // Endiness is built at 5/4 scale, rounded to integer model units.
                        float scale=continent==7 ? .8f : 1f;
                        float x=v[j]*scale, z=v[j+2]*scale;
                        float radius=Math.max(Math.abs(x),Math.abs(z));
                        if(radius<960f || radius>1080f)return false;
                        float length=x*z/radius;
                        // A shared miter on all four corners. Both triangles meet at the same grain sample.
                        // Reset the grain direction only at actual strip endpoints.
                        float offset=length < -240 ? (length+1080)/840f : (length<=240 ? (240-length)/480f : (length-240)/840f);
                        u=.002f+.996f*offset;
                        float dist=radius-960f;
                        float section=dist==0 ? -v[j+1]*scale : 30+dist;
                        y=.03f+section*.00620f;
                        w=h=1;mid=0;
                    }
                    case PROPS -> {
                        u+=((page&15)-5)*256;
                        // DRGN0/5711 part 1, faces 11, 19 and 8. The sloping
                        // cap of the east pillar used eight sideways rows.
                        // Continue the strata over the lip and down the face.
                        if(continent==6 && clut==31092 && v[j]>0) {
                            if((u==174 || u==203) && (y==68 || y==76)) {
                                u=v[j]>42 ? 203 : 174;
                                y=v[j+1]==-96 ? 70 : 90;
                            } else if((u==171 || u==207) && y==101) {
                                y=108;
                            }
                        }
                        // Three Tiberoa quads straddle the PSX U byte boundary
                        // in the 16px TIM at DRGN0/5699/14.
                        if(continent==2&&clut==31285&&u==7)u+=256;
                        if(u>=512) {
                            u-=512;
                            if(y>=128){u+=256;y-=128;}
                            y+=256;
                        }
                        w=512;h=384;
                        if(material.name.equals("north-grove")){
                            w=h=128;
                            switch(clut){
                                case 31479 -> {u-=128;y-=128;}
                                case 31222 -> {u-=continent==0 ? 352 : 384;y-=192;}
                                case 31733 -> {u-=continent==0 ? 96 : 128;y-=continent==0 ? 32 : 256;}
                                case 31735 -> {
                                    int start=j-j%(4*STRIDE);
                                    if(start+4*STRIDE>v.length)return false;
                                    float mean=0;
                                    for(int k=start;k<start+4*STRIDE;k+=STRIDE)mean+=.25f*(v[k]+v[k+2]);
                                    // The same grove is rotated at the southern exit.
                                    if(continent==0)mean=931.5f-mean;
                                    int index=Math.round((mean+294f)/34f)&3;
                                    u-=continent==0 ? 64 : 384;
                                    y=y-(continent==0 ? 32 : 64)+16*index;
                                }
                                default -> {return false;}
                            }
                        }
                    }
                    case SHIP -> u-=64;
                    case COOLON -> u-=128;
                    case SPHERE -> y-=128;
                    case PLAYER -> {
                        if(material.name.equals("leader-miranda")) {
                            w=128;
                            if((clut>>>6&15)==0)u+=64;
                        }
                    }
                }
                if(u<0||y<0||u+mid>w||y+mid>h)return false;
                any=changed=true;
                if(commit) {
                    v[j+7]=(u+mid)/w;
                    v[j+8]=(y+mid)/h;
                    v[j+9]=page|0x180;
                }
            }
            if(commit&&changed)mesh.update();
        }
        return any;
    }

    // The smaller atlas has wider texels, so the edge samples above would blend
    // with the neighbouring tile. Move them in to its own first texel centre,
    // measured on the half-size level that load adds for the ground.
    // This comes after refine, which recognises meshes by their full-size UVs.
    private static void inset(MeshObj obj,Texture atlas) {
        if(atlas.width>=4096)return;
        float half=512f/atlas.width;
        for(var mesh:obj.meshes) {
            float[] v=mesh.vertices();
            boolean changed=false;
            for(int j=0;j<v.length;j+=STRIDE) {
                if(((int)v[j+15]&2)==0)continue;
                for(int k=j+7;k<=j+8;k++) {
                    float at=v[k]*512, tile=(float)Math.floor(at/128)*128;
                    float moved=Math.max(tile+half,Math.min(tile+128-half,at));
                    if(moved!=at){v[k]=moved/512;changed=true;}
                }
            }
            if(changed)mesh.update();
        }
    }

    private static float terrainUv(float uv) {
        return uv+switch((int)uv&127) {
            case 0 -> .0625f;
            case 127 -> .9375f;
            default -> .5f;
        };
    }

    // DRGN0/5717 scrolls only the top-left 32x32 tile. Read the distinct
    // third VRAM word of its current row so menu pauses, fades and changes
    // of frame rate use the same phase as the retail texture animation.
    private static final int[] ROWS={
        0x7cfe,0x39dc,0x2598,0x1457,0x2468,0x7977,0xde82,0xcd72,
        0x8852,0x6742,0x6731,0x6721,0x3631,0x2213,0x1301,0xca30,
        0xfe51,0xeb20,0xc401,0xb400,0xc510,0xc741,0x7643,0x8db6,
        0xcfd7,0xae94,0x6c62,0x4b41,0x4b52,0x5c87,0x9cb8,0x9aa8
    };
    private MeshObj sphere;
    private int row;
    private void scrollSphere(MeshObj obj) {
        if(sphere!=obj){sphere=obj;row=0;}
        int word=GPU.getPixel15(706,384);
        if(word==ROWS[row])return;
        int next=0;
        while(next<ROWS.length&&word!=ROWS[next])next++;
        if(next==ROWS.length)return;
        for(var mesh:obj.meshes) {
            var v=mesh.vertices();
            for(int j=0;j<v.length;j+=STRIDE)
                if(v[j+7]<.5f)v[j+8]+=(next-row)/112f;
            mesh.update();
        }
        row=next;
    }

    private Texture load(String name)throws IOException {
        try(var stream=Art.open(EndinessScenery.class,"EndinessScenery",name+".png")) {
            if(stream==null)throw new IOException(name);
            var bytes=stream.readAllBytes();
            var direct=java.nio.ByteBuffer.allocate(bytes.length);
            try {
                direct.put(bytes).flip();
                // A filtered black cutout becomes a dark, opaque rim in the PSX shader.
                boolean linear=switch(name) {
                    case "north-grove","props-0","props-2","props-3","props-4","props-6" -> false;
                    default -> true;
                };
                var tex=Texture.create("Endiness "+name,b->{
                    Art.pixels(b,direct);
                    b.minFilter(linear);
                    b.magFilter(linear);
                    b.wrapS(false);
                    b.wrapT(false);
                });
                if(name.startsWith("terrain-") && tex instanceof legend.core.renderer.opengles.GlesTexture) {
                    // Few levels only. Keep samples close to their own tile in the folded map.
                    int active=GLES20.glGetInteger(GLES20.GL_ACTIVE_TEXTURE);
                    GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
                    tex.use(0);
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES30.GL_TEXTURE_MAX_LEVEL,tex.width>=4096?2:1);
                    GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D);
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR_MIPMAP_LINEAR);
                    if(GLES.getCapabilities().GL_EXT_texture_filter_anisotropic) {
                        float max=GLES20.glGetFloat(EXTTextureFilterAnisotropic.GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT);
                        GLES20.glTexParameterf(GLES20.GL_TEXTURE_2D,EXTTextureFilterAnisotropic.GL_TEXTURE_MAX_ANISOTROPY_EXT,Math.min(max,4f));
                    }
                    GLES20.glActiveTexture(active);
                }
                tex.persistent=true;
                return tex;
            } finally {
                
            }
        }
    }
}

