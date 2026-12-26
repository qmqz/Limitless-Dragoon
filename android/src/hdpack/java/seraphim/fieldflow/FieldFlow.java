package seraphim.fieldflow;

import java.io.*;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.CRC32;
import legend.core.GameEngine;
import legend.core.renderer.*;
import legend.core.renderer.opengles.GlesShader;
import legend.game.modding.events.submap.SubmapLoadEvent;
import legend.game.submap.RetailSubmap;
import legend.game.tmd.TmdMeshObj;
import legend.game.types.Model124;
import legend.game.unpacker.Loader;
import org.apache.logging.log4j.LogManager;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;
import org.lwjgl.system.MemoryUtil;
import static legend.game.Graphics.vsyncMode_8007a3b8;
import static legend.game.tmd.TmdObjLoader.VERTEX_SIZE;
import static legend.game.android.ModGl.*;

/** Retail additive DRGN0 strips and DRGN0/6680 smoke. The engine retains the TMD, geometry,
 * lights, depth testing, live CLUT, blend mode and material order. */
@Mod(id="field_flow", version="^3.0.0")
public final class FieldFlow {
    static final org.apache.logging.log4j.Logger LOG=LogManager.getLogger(FieldFlow.class);
    record Layer(int mode,int speed,float a,float b,float c,float d) {
        Layer(Scanner s){this(s.nextInt(),s.nextInt(),s.nextFloat(),s.nextFloat(),s.nextFloat(),s.nextFloat());}
    }
    record Route(int file,long model,long tim,int count,Layer top,Layer bottom){}
    private final Map<Integer,Route> routes=new HashMap<>();
    private Field model;
    private byte[] waves;
    private static byte[] read(String name)throws IOException {
        try(var src=FieldFlow.class.getResourceAsStream(name)){
            if(src==null)throw new IOException(name);
            return src.readAllBytes();
        }
    }
    public FieldFlow(){
        try(var src=new Scanner(FieldFlow.class.getResourceAsStream("routes.txt")).useLocale(Locale.ROOT)){
            if(VERTEX_SIZE!=16)return;
            while(src.hasNextInt())routes.put(src.nextInt(),new Route(src.nextInt(),src.nextLong(),src.nextLong(),src.nextInt(),new Layer(src),new Layer(src)));
            model=RetailSubmap.class.getDeclaredField("submapModel_800d4bf8");
            model.setAccessible(true);
            GameEngine.EVENTS.register(this);
        } catch(Exception ex){LOG.warn("FieldFlow inactive on this build",ex);}
    }
    private static long signature(int file){
        CRC32 crc=new CRC32();crc.update(Loader.loadFileSync("SECT/DRGN0.BIN/"+file+"/0").getBytes());return crc.getValue();
    }
    @EventListener public void load(SubmapLoadEvent e){
        if(!(e.getSubmap() instanceof RetailSubmap map))return;
        var route=routes.get(map.cut);
        if(route==null)return;
        try{
            var clock=(Model124)model.get(map);
            if(clock.modelParts_00.length!=1)return;
            var p=clock.modelParts_00[0].tmd_08;
            if(!p.name.equals("DRGN0/"+route.file+" obj 0") || p.n_primitive_14!=route.count ||
                !(p.getObj() instanceof TmdMeshObj obj) || signature(route.file)!=route.model ||
                signature(route.file+1)!=route.tim)return;
            Mesh candidate=null;int slot=-1;
            for(int i=0;i<obj.meshes.length;i++){
                var mesh=obj.meshes[i];
                if(!mesh.textured() || mesh.translucencyMode()!=Translucency.B_PLUS_F)continue;
                if(mesh instanceof Flow || candidate!=null)return;
                candidate=mesh;slot=i;
            }
            if(candidate==null)return;
            if(waves==null)waves=read("waves.raw");
            if(waves.length!=1024*896*4)return;
            obj.meshes[slot]=new Flow(candidate,clock,route,waves,map.cut);
            LOG.info("FieldFlow cut {} modes {} {}",map.cut,route.top.mode,route.bottom.mode);
            if((map.cut==13 || map.cut==742) && route.file==6680){
                for(int i=0;i<obj.meshes.length;i++){
                    Mesh m=obj.meshes[i];
                    if(m instanceof Flow || !m.textured() || !m.translucent() ||
                        m.translucencyMode()!=Translucency.B_MINUS_F || !smokeStrip(m.vertices()))continue;
                    obj.meshes[i]=new Flow(m,clock,route,waves,map.cut);
                    LOG.info("FieldFlow smoke cut {} (28 quads)",map.cut);
                    break;
                }
            }
        }catch(Exception ex){LOG.warn("FieldFlow retained stock overlay for "+map.cut,ex);}
    }

    // RetailSubmap relocates the source to VRAM (1008,256), adding 192 to U.
    // Require the whole mesh to be the original 28 quads on the right half.
    static boolean smokeStrip(float[] v){
        if(v==null || v.length!=28*4*VERTEX_SIZE)return false;
        for(int i=0;i<v.length;i+=VERTEX_SIZE){
            if(v[i+7]<224 || v[i+7]>255 || v[i+8]<0 || v[i+8]>55 ||
                v[i+9]!=0x5f || v[i+10]!=0x5c3f || ((int)v[i+15]&0x1a)!=0x1a)return false;
        }
        return true;
    }

    static final class Flow implements Mesh {
        final Mesh mesh; final Model124 clock; final Route route; final int cut;
        final boolean smoke;
        final int[] track={-1,-1}; final double[] phase={0,0};
        final byte[] waves;
        int stamp=-1,src,prog;
        int[] from,to;
        boolean failed;
        Texture field;
        static final String[] shared={"modelIndex","usePs1Depth","clutOverride","tpageOverride","recolour","uvOffset","discardTranslucency","tmdTranslucency","tex24","tex15"};
        final float[] colour=new float[3];
        Flow(Mesh m,Model124 clock,Route route,byte[] waves,int cut)throws IOException {
            this.mesh=m;this.clock=clock;this.route=route;this.waves=waves;this.cut=cut;
            smoke=m.translucencyMode()==Translucency.B_MINUS_F;
            if(smoke)return; // The engine scrolls the source in VRAM.
            for(int i=0;i<clock.animationMetrics_d0.length;i++){
                var a=clock.animationMetrics_d0[i];
                if(!clock.animateTextures_ec[i] || a==null || a.length<7 || a[1]!=0 || a[3]!=64 || a[4]!=56 ||
                     a[5]!=0 || a[2]!=0 && a[2]!=56)continue;
                int k=a[2]/56;
                if(a[6]==layer(k).speed)track[k]=i;
            }
            for(int k=0;k<2;k++)if(layer(k).mode>=0 && track[k]<0)throw new IOException("Changed scroll track "+k);
        }
        Layer layer(int k){return k==0?route.top:route.bottom;}
        void advance(){
            int t=clock.currentKeyframe_94*65536+clock.subFrameIndex;
            if(t==stamp)return;
            int frames=Math.max(1,Math.round((4/Math.max(1,vsyncMode_8007a3b8))*clock.interpolationScale));
            for(int k=0;k<2;k++)if(track[k]>=0 && clock.animateTextures_ec[track[k]] && !(stamp<0 && t==0)){
                int rate=layer(k).speed;
                double step=rate<16?1d/rate:rate/16d;
                phase[k]=(phase[k]+step*Math.min(1,2d/frames)/56d)%1d;
            }
            stamp=t;
        }
        void shader(int type,String glsl)throws IOException{
            int object=glCreateShader(type);
            try{
                glShaderSource(object,glsl);glCompileShader(object);
                if(glGetShaderi(object,GL_COMPILE_STATUS)==0)throw new IOException(glGetShaderInfoLog(object));
                glAttachShader(prog,object);
            }finally{glDeleteShader(object);}
        }
        void block(String name,int slot){
            int index=glGetUniformBlockIndex(prog,name);
            if(index!=GL_INVALID_INDEX)glUniformBlockBinding(prog,index,slot);
        }
        static int location(int program,String key)throws IOException{
            int i=glGetUniformLocation(program,key);
            if(i<0)throw new IOException("Missing parameter "+key);
            return i;
        }
        static String[] buildSources(boolean smoke)throws IOException{
            String fs=Files.readString(Path.of("gfx/shaders/tmd.fsh"));
            String vs=Files.readString(Path.of("gfx/shaders/tmd.vsh"));
            String gs=Files.readString(Path.of("gfx/shaders/tmd.gsh"));
            String body=new String(read(smoke?"smoke.glsl":"sample.glsl"),StandardCharsets.UTF_8);
            String material="if(vertBpp == 0 || vertBpp == 1) {";
            if(!fs.contains(material) || !vs.contains("vs_out.vertUv = inUv;") || !vs.contains("gl_Position = camera * t.model * pos;"))
                throw new IOException("Unsupported field shader layout");
            // Evaluate continuous liquid coordinates before the screen/camera
            // offset, without moving a vertex or touching the shared mesh.
            if(!smoke)vs=vs.replace("void main() {","uniform ivec2 fieldMode; uniform vec4 fieldTop; uniform vec4 fieldBottom;\nvoid main() {")
                .replace("gl_Position = camera * t.model * pos;","gl_Position = camera * t.model * pos; vec2 fieldXY = gl_Position.xy / max(gl_Position.z, 0.001);")
                .replace("vs_out.vertUv = inUv;","""
                    vs_out.vertUv = inUv;
                    if(vs_out.vertBpp==0 && vs_out.translucency==1 && inUv.x>=192.0 && inUv.x<=255.0 &&
                        inUv.y>=0.0 && inUv.y<112.0 && int(inClut)>>6 == 368+int(inUv.y)/56) {
                        int k=int(inUv.y)/56;
                        if(fieldMode[k]!=-2) {
                            vs_out.vertFlags |= (k+1)<<8;
                            if(fieldMode[k]>=0){
                                vec4 basis=k==0?fieldTop:fieldBottom;
                                vs_out.vertUv=vec2(dot(fieldXY,basis.xy),dot(fieldXY,basis.zw));
                            }
                        }
                    }
                    """);
            String branch=smoke?"if(vertBpp == 0 && translucency == 2) { texColour=sampleSmoke(); } else ":
                "if((vertFlags & 768)!=0) { texColour=sampleField((vertFlags>>8)-1); } else ";
            fs=fs.replace("void main() {",body+"\nvoid main() {").replace(material,branch+material);
            return new String[]{vs,gs,fs};
        }
        boolean constantsSet;
        void prepare(int active)throws IOException{
            constantsSet=false;
            cleanup();src=active;
            String[] sources=buildSources(smoke);
            prog=glCreateProgram();
            shader(GL_VERTEX_SHADER,sources[0]);
            if(legend.game.android.GlesCompat.geometryShaders)shader(GL_GEOMETRY_SHADER,sources[1]);
            shader(GL_FRAGMENT_SHADER,sources[2]);
            glLinkProgram(prog);
            if(glGetProgrami(prog,GL_LINK_STATUS)==0)throw new IOException(glGetProgramInfoLog(prog));
            block("transforms",ShaderUniformBuffer.TRANSFORM);block("transforms2",ShaderUniformBuffer.TRANSFORM2);
            block("lighting",ShaderUniformBuffer.LIGHTING);block("projectionInfo",ShaderUniformBuffer.PROJECTION_INFO);
            block("scissor",ShaderUniformBuffer.SCISSOR);block("clutAnimation",ShaderUniformBuffer.CLUT_ANIMATION);
            from=new int[shared.length];to=new int[shared.length+5];
            for(int i=0;i<shared.length;i++){from[i]=location(src,shared[i]);to[i]=location(prog,shared[i]);}
            if(smoke){LOG.info("FieldFlow smoke active for {}",cut);return;}
            String[] extra={"fieldMode","fieldTop","fieldBottom","fieldPhase","waveMaps"};
            for(int i=0;i<5;i++)to[10+i]=location(prog,extra[i]);
            var buf=MemoryUtil.memAlloc(waves.length);
            try{
                buf.put(waves).flip();
                field=Texture.create("FieldFlow "+cut,b->{b.data(buf,1024,896);b.minFilter(true);b.magFilter(true);b.wrapS(true);b.wrapT(true);});
            }finally{MemoryUtil.memFree(buf);}
            LOG.info("FieldFlow active for {}",cut);
        }
        void apply(){
            glUseProgram(prog);
            for(int i=0;i<shared.length;i++){
                switch(i) {
                    case 0,6 -> glUniform1f(to[i],glGetUniformf(src,from[i]));
                    case 2,3,5 -> {glGetUniformfv(src,from[i],colour);glUniform2f(to[i],colour[0],colour[1]);}
                    case 4 -> {glGetUniformfv(src,from[i],colour);glUniform3f(to[i],colour[0],colour[1],colour[2]);}
                    default -> glUniform1i(to[i],glGetUniformi(src,from[i]));
                }
            }
            if(smoke)return;
            if(!constantsSet){
                glUniform2i(to[10],route.top.mode,route.bottom.mode);
                for(int k=0;k<2;k++){var a=layer(k);glUniform4f(to[11+k],a.a,a.b,a.c,a.d);}
                glUniform1i(to[14],5);
                constantsSet=true;
            }
            glUniform2f(to[13],(float)phase[0],(float)phase[1]);
            field.use(5);
        }
        void render(boolean range,int start,int count){
            int before=0,activeTexture=0;
            if(!failed && ShaderManager.getShader(RenderEngine.TMD_SHADER) instanceof GlesShader<?>){
                before=glGetInteger(GL_CURRENT_PROGRAM);activeTexture=glGetInteger(GL_ACTIVE_TEXTURE);
                if(before!=0)try{
                    if(before!=src || prog==0)prepare(before);
                    if(!smoke)advance();
                    apply();
                }catch(Exception ex){
                    glUseProgram(before);glActiveTexture(activeTexture);
                    failed=true;cleanup();LOG.warn("FieldFlow fallback "+cut,ex);
                }
            }
            try{if(range)mesh.draw(start,count);else mesh.draw();}
            finally{if(before!=0){glUseProgram(before);glActiveTexture(activeTexture);}}
        }
        void cleanup(){
            if(field!=null){field.delete();field=null;}
            if(prog!=0)glDeleteProgram(prog);
            prog=src=0;
        }
        public void draw(){render(false,0,0);}
        public void draw(int start,int count){render(true,start,count);}
        public void delete(){cleanup();mesh.delete();}
        public void update(){mesh.update();}
        public void attribute(int i,long o,int n,int s){mesh.attribute(i,o,n,s);}
        public float[] vertices(){return mesh.vertices();}
        public boolean textured(){return mesh.textured();}
        public boolean translucent(){return mesh.translucent();}
        public Translucency translucencyMode(){return mesh.translucencyMode();}
    }
}
