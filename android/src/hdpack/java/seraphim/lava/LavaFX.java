package seraphim.lava;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import legend.core.renderer.BufferUsage;
import legend.core.renderer.VertexOrder;
import static legend.game.android.ModGl.*;
import java.util.Map;
import legend.core.GameEngine;
import legend.core.renderer.Mesh;
import legend.core.renderer.Texture;
import legend.core.renderer.Translucency;
import legend.game.modding.events.submap.SubmapLoadEvent;
import legend.game.submap.RetailSubmap;
import legend.game.tmd.TmdMeshObj;
import legend.game.types.Model124;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;
import org.lwjgl.system.MemoryUtil;

import static legend.game.Graphics.vsyncMode_8007a3b8;
import static legend.game.tmd.TmdObjLoader.VERTEX_SIZE;

/** Replace sampling on the two moving strips of the original DRGN0 volcano model. */
@Mod(id="lava_fx",version="^3.0.0")
public final class LavaFX {
    private static final Logger LOG=LogManager.getLogger(LavaFX.class);
    private static final int W=1024,H=896;
    private static final Map<Integer,Integer> COUNTS=Map.of(
        115,141,116,79,117,111,118,134,119,198,120,90,121,127,123,64);
    private final VarHandle modelField;

    public LavaFX(){
        VarHandle field=null;
        try {
            field=MethodHandles.privateLookupIn(RetailSubmap.class,MethodHandles.lookup())
                .findVarHandle(RetailSubmap.class,"submapModel_800d4bf8",Model124.class);
        } catch(ReflectiveOperationException ex) {
            LOG.warn("LavaFX cannot access the overlay on this engine build",ex);
        }
        modelField=field;
        if(field!=null) GameEngine.EVENTS.register(this);
    }

    @EventListener
    public void loaded(SubmapLoadEvent event) {
        if(!(event.getSubmap() instanceof RetailSubmap map) || !COUNTS.containsKey(map.cut)) return;
        try {
            var model=(Model124)modelField.get(map);
            if(model.modelParts_00.length!=1) throw new IOException("Unexpected model");
            var part=model.modelParts_00[0].tmd_08;
            if(part.n_primitive_14!=COUNTS.get(map.cut) || !(part.getObj() instanceof TmdMeshObj obj))
                throw new IOException("Unknown volcano overlay");
            for(int k=0;k<2;k++){
                var motion=model.animationMetrics_d0[k];
                if(motion==null || motion.length<7 || motion[2]!=56*k || motion[3]!=64 || motion[4]!=56 ||
                    motion[5]!=0 || motion[6]<=0) throw new IOException("Unexpected flow");
            }

            for(var mesh:obj.meshes) {
                if(!mesh.textured() || !mesh.translucent() || (mesh instanceof Surface)) return;
                var v=mesh.vertices();
                for(int i=0;i<v.length;i+=VERTEX_SIZE) {
                    if(v[i+7]<192 || v[i+7]>255 || v[i+8]<0 || v[i+8]>111 ||
                        ((int)v[i+9]&0x180)!=0 || ((int)v[i+10]>>6)!=368+(int)v[i+8]/56)
                        throw new IOException("Unexpected volcano UV or palette at "+i+" "+v[i+7]+"/"+v[i+8]+"/"+v[i+10]);
                }
            }
            var flow=new Flow(model,map.cut,obj.meshes);
            for(int i=0;i<obj.meshes.length;i++) obj.meshes[i]=new Surface(obj.meshes[i],flow,i==0);
            LOG.info("LavaFX v04 cut {} installed {} animated surface passes",map.cut,obj.meshes.length);
        } catch(IOException | RuntimeException ex) {
            LOG.warn("LavaFX kept the original overlay in cut "+map.cut,ex);
        }
    }

    private static byte[] resource(String name,int length)throws IOException {
        try(var s=LavaFX.class.getResourceAsStream(name)){
            if(s==null) throw new IOException("Missing "+name);
            byte[] bytes=s.readAllBytes();
            if(bytes.length!=length) throw new IOException("Invalid "+name);
            return bytes;
        }
    }

    // Construct a private TMD variant, leaving the engine program and its files intact.
    // Copy the live projection, clipping and model state for the duration of this draw.
    private static final class Furnace {
        final int id=glCreateProgram();
        final int effect,phase,travel;
        int previous;
        final String[] names={"modelIndex","discardTranslucency","recolour","usePs1Depth","tmdTranslucency"};
        final int[] src=new int[names.length],dest=new int[names.length];
        final float[] tint=new float[3];
        Furnace() throws IOException {
            if(!legend.game.android.GlesCompat.geometryShaders) throw new IOException("Compatibility renderer");
            try {
                var root=Path.of("gfx/shaders");
                var f=Files.readString(root.resolve("tmd.fsh"));
                String key="texture(tex24, vertUv + uvOffset)";
                if(!f.contains(key) || !f.contains("void main()")) throw new IOException("Unrecognised TMD shader");
                try(var file=LavaFX.class.getResourceAsStream("flow.glsl")){
                    if(file==null) throw new IOException("Missing lava shader");
                    f=f.replace("void main()",new String(file.readAllBytes(),StandardCharsets.UTF_8)+"\nvoid main()")
                       .replace(key,"villude(vertUv + uvOffset)");
                }
                attach(GL_VERTEX_SHADER,Files.readString(root.resolve("tmd.vsh")));
                attach(GL_GEOMETRY_SHADER,Files.readString(root.resolve("tmd.gsh")));
                attach(GL_FRAGMENT_SHADER,f);
                glLinkProgram(id);
                if(glGetProgrami(id,GL_LINK_STATUS)==0) throw new IOException(glGetProgramInfoLog(id));
                effect=glGetUniformLocation(id,"effect");
                phase=glGetUniformLocation(id,"phase");
                travel=glGetUniformLocation(id,"travel");
            } catch(IOException | RuntimeException e) {
                glDeleteProgram(id);
                throw e;
            }
        }
        void attach(int type,String source)throws IOException {
            int shader=glCreateShader(type);
            try {
                glShaderSource(shader,source);
                glCompileShader(shader);
                if(glGetShaderi(shader,GL_COMPILE_STATUS)==0) throw new IOException(glGetShaderInfoLog(shader));
                glAttachShader(id,shader);
            } finally {glDeleteShader(shader);}
        }
        void bind(int program){
            glUseProgram(id);
            if(previous!=program) {
                for(String block:new String[]{"transforms","transforms2","lighting","projectionInfo","clutAnimation","scissor"}){
                    int to=glGetUniformBlockIndex(id,block),from=glGetUniformBlockIndex(program,block);
                    if(to!=-1 && from!=-1) glUniformBlockBinding(id,to,glGetActiveUniformBlocki(program,from,GL_UNIFORM_BLOCK_BINDING));
                }
                for(int i=0;i<names.length;i++){
                    src[i]=glGetUniformLocation(program,names[i]);
                    dest[i]=glGetUniformLocation(id,names[i]);
                }
                glUniform1i(glGetUniformLocation(id,"tex24"),0);
                glUniform1i(glGetUniformLocation(id,"tex15"),1);
                glUniform1i(glGetUniformLocation(id,"furnace"),2);
                previous=program;
            }
            for(int i=0;i<names.length;i++) if(src[i]>=0 && dest[i]>=0) {
                switch(i){
                    case 0,1 -> glUniform1f(dest[i],glGetUniformf(program,src[i]));
                    case 2 -> { glGetUniformfv(program,src[i],tint); glUniform3fv(dest[i],tint); }
                    default -> glUniform1i(dest[i],glGetUniformi(program,src[i]));
                }
            }
        }
    }

    private static Texture fields(int cut,boolean reflection)throws IOException{
        byte[] heat=resource(reflection?"crust.raw":"heat.raw",W*H),mist=resource(switch(cut){case 118,120,123 -> "mist.raw"; default -> "steam.raw";},W*H);
        byte[] dx=resource("dx.raw",W*H),dy=resource("dy.raw",W*H);
        var bytes=MemoryUtil.memAlloc(W*H*4);
        try{
            for(int i=0;i<W*H;i++) bytes.put(heat[i]).put(mist[i]).put(dx[i]).put(dy[i]);
            bytes.flip();
            return Texture.create("Villude flow "+cut,b->{
                b.data(bytes,W,H); b.minFilter(true); b.magFilter(true); b.wrapS(true); b.wrapT(true);
            });
        } finally {MemoryUtil.memFree(bytes);}
    }

    private static Texture lut(int cut)throws IOException{
        byte[] rgb=resource(cut+".lut",8*256*3);
        var bytes=MemoryUtil.memAlloc(8*256*4);
        try{
            for(int i=0;i<rgb.length;i+=3)bytes.put(rgb,i,3).put((byte)255);
            bytes.flip();
            return Texture.create("Villude palette "+cut,b->{
                b.data(bytes,256,8); b.minFilter(true); b.magFilter(true); b.wrapS(false); b.wrapT(false);
            });
        } finally {MemoryUtil.memFree(bytes);}
    }

    private static final class Flow {
        final Model124 model;
        final int hot,cut;
        final Mesh[][] passes=new Mesh[4][3];
        Texture image,ramp,reflected;
        Furnace furnace;
        final double[] scroll={0,0};
        int last=-1,serial;
        float phase;
        Flow(Model124 model,int cut,Mesh[] original)throws IOException{
            this.model=model;
            this.cut=cut;
            hot=cut==121?0:1;
            phase=hot;
            try {
                for(var mesh:original) {
                    int mode=mesh.translucencyMode().ordinal();
                    if(mode==0 || passes[mode][0]!=null || passes[mode][1]!=null)
                        throw new IOException("Unknown volcano blend layout");
                    for(int k=0;k<2;k++) passes[mode][k]=surface(mode,k);
                    if(cut==119 && mode==2){
                        passes[mode][2]=surface(mode,2);
                        if(passes[mode][2]==null)throw new IOException("Missing reflected light");
                    }
                    if(passes[mode][0]==null && passes[mode][1]==null)throw new IOException("Missing volcano surface");
                }
                furnace=new Furnace();
                image=fields(cut,false);
                if(cut==119)reflected=fields(cut,true);
                ramp=lut(cut);
            } catch(IOException|RuntimeException ex) { delete(); throw ex; }
        }
        Mesh surface(int mode,int strip)throws IOException{
            try(var stream=LavaFX.class.getResourceAsStream(cut+"-"+mode+"-"+strip+".bin")){
                if(stream==null)return null;
                var data=ByteBuffer.wrap(stream.readAllBytes());
                int vertices=data.getInt(),triangles=data.getInt();
                if(vertices<3 || vertices>65535 || triangles<=0 ||
                    (long)vertices*32+(long)triangles*6!=data.remaining()) throw new IOException("Bad surface");
                float[] v=new float[vertices*VERTEX_SIZE];
                for(int i=0;i<v.length;i+=VERTEX_SIZE){
                    v[i]=data.getFloat();v[i+1]=data.getFloat();v[i+2]=data.getFloat();
                    v[i+3]=i/VERTEX_SIZE;
                    v[i+7]=data.getFloat();v[i+8]=data.getFloat();
                    v[i+9]=0x180|(mode<<5);
                    v[i+11]=data.getFloat();v[i+12]=data.getFloat();v[i+13]=data.getFloat();
                    v[i+14]=1;
                    v[i+15]=14; // Unlit textured Gouraud, preserve blend
                }
                int[] indices=new int[triangles*6];
                for(int j=0;j<indices.length;j+=2){
                    int n=data.getShort()&65535;
                    if(n>=vertices) throw new IOException("Bad index");
                    indices[j]=indices[j+1]=n;
                }
                var mesh=GameEngine.RENDERER.api().makeMesh("LavaFX "+cut+" pass "+mode+"/"+strip,
                    VertexOrder.TRIANGLES_ADJACENCY,v,indices,true,true,Translucency.of(mode),BufferUsage.STATIC);
                int[] sizes={4,3,2,1,1,4,1};
                for(int j=0,offset=0;j<sizes.length;offset+=sizes[j++])
                    mesh.attribute(j,offset,sizes[j],VERTEX_SIZE);
                return mesh;
            }
        }

        void tick() {
            // Keep motion on the overlay animation clock, including pauses.
            int frame=(model.currentKeyframe_94<<16)+model.subFrameIndex;
            if(last==frame)return;
            last=frame;
            int frames=Math.max(1,Math.round((4/Math.max(1,vsyncMode_8007a3b8))*model.interpolationScale));
            double scale=Math.min(1.,2./frames);
            for(int k=0;k<2;k++) if(model.animateTextures_ec[k]){
                int speed=model.animationMetrics_d0[k][6];
                double rate=speed<16?1./speed:speed/16.;
                scroll[k]=(scroll[k]+rate*scale)%56.;
            }
            var clut=model.clutAnimations_a4;
            if(clut!=null && clut.used_04[0] && clut.clutIndex_18[0]==hot){
                int p=clut.clutAnimation_20[0].dataStream_04[clut.dataIndex_08[0]*2];
                if(p>=2 && p<8)phase=serial==0?p:phase+(p-phase)*.25f;
            }
            serial++;
            if(Boolean.getBoolean("disc1.smoke") && (serial==2 || serial==33 || serial==72 || serial==408 || serial==296))
                LOG.info("LavaFX v04 cut {} frame {} offsets {} / {} palette {}",cut,serial,scroll[0],scroll[1],phase);
        }

        void draw(int mode) {
            tick();
            int previous=glGetInteger(GL_CURRENT_PROGRAM);
            try{
                furnace.bind(previous);
                ramp.use(2);
                image.use(0);
                for(int k=0;k<passes[mode].length;k++){
                    var mesh=passes[mode][k];
                    if(mesh==null)continue;
                    int layer=k==2?hot:k;
                    if(k==2)reflected.use(0);
                    int kind=cut==119 && layer==hot ? (k==2?4:6) : (k==hot?(mode==2?2:1):0);
                    glUniform1i(furnace.effect,kind);
                    glUniform1f(furnace.travel,(float)(scroll[layer]/56.));
                    glUniform1f(furnace.phase,((layer==hot?phase:k)+.5f)/8);
                    mesh.draw();
                    if(kind>=2 && glGetInteger(GL_BLEND_EQUATION_RGB)==GL_FUNC_REVERSE_SUBTRACT){
                        // A few original pools contain only subtractive geometry.
                        // Add luminous fissures over those same depth-tested plates.
                        glBlendEquationSeparate(GL_FUNC_ADD,GL_FUNC_REVERSE_SUBTRACT);
                        try{glUniform1i(furnace.effect,kind+1);mesh.draw();}
                        finally{glBlendEquation(GL_FUNC_REVERSE_SUBTRACT);}
                    }
                }
            } finally {glUseProgram(previous);}
        }
        void delete(){
            if(furnace!=null)glDeleteProgram(furnace.id);
            if(image!=null)image.delete();
            if(reflected!=null)reflected.delete();
            if(ramp!=null)ramp.delete();
            for(var pair:passes)for(var mesh:pair)if(mesh!=null)mesh.delete();
        }
    }
    private static final class Surface implements Mesh {
        final Mesh mesh;
        final Flow flow;
        final boolean owner;
        final int mode;
        Surface(Mesh mesh,Flow flow,boolean owner){
            this.mesh=mesh;this.flow=flow;this.owner=owner;
            mode=mesh.translucencyMode().ordinal();
        }
        public void draw(){flow.draw(mode);}
        public void draw(int start,int count){flow.draw(mode);}
        public void update(){mesh.update();}
        public void delete(){if(owner)flow.delete();mesh.delete();}
        public void attribute(int index,long offset,int size,int stride){mesh.attribute(index,offset,size,stride);}
        public float[] vertices(){return mesh.vertices();}
        public boolean textured(){return mesh.textured();}
        public boolean translucent(){return mesh.translucent();}
        public Translucency translucencyMode(){return mesh.translucencyMode();}
    }
}
