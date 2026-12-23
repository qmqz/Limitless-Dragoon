package seraphim.water;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import legend.core.renderer.*;
import legend.core.renderer.opengl.GlShader;
import legend.game.submap.EnvironmentRenderingMetrics24;
import legend.game.submap.RetailSubmap;
import legend.game.submap.SMap;
import legend.game.tmd.TmdMeshObj;
import legend.game.types.Model124;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.system.MemoryUtil;

import static legend.core.GameEngine.CONFIG;
import static legend.game.EngineStates.currentEngineState_8004dd04;
import static legend.game.tmd.TmdObjLoader.QUAD_FLAG;
import static legend.game.tmd.TmdObjLoader.VERTEX_SIZE;
import static org.lwjgl.opengl.GL11C.glGetInteger;
import static org.lwjgl.opengl.GL20C.*;
import static org.lwjgl.opengl.GL31C.*;

/** Reflections on painted water. The plate is drawn with one extra step in its fragment stage;
 *  the plate and cutout textures, depth and drawing order stay exactly as the game made them. */
final class TownWater {
    private static final Logger LOG=LogManager.getLogger(TownWater.class);
    private static final String[] FLOATS={"modelIndex","discardTranslucency","translucency","alpha","useTextureAlpha"};
    private static final String[] VECTORS={"clutOverride","tpageOverride","uvOffset"};
    /** Plate size at half resolution, the part the maps cover, camera, look, cutouts that repeat some of the water */
    private record Area(int art,int w,int h,int left,int top,int right,int bottom,float distance,float pitch,
        float width,float strength,float lamps,float waves,float red,float green,float blue,float most,Set<Integer> cutouts) {}

    /** Faces of the game's own water that lie on the new water: first vertex of each, per mesh of the scene's effect model */
    private record Old(int primitives,int slot,int vertices,int[] faces) {}

    private final Map<Integer,Area> areas=new java.util.HashMap<>();
    private final Map<Integer,float[]> foam=new java.util.HashMap<>();
    private final Map<Integer,List<Old>> old=new java.util.HashMap<>();
    private final List<Runnable> restore=new ArrayList<>();
    private final List<Texture> loaded=new ArrayList<>();
    private final VarHandle background,plateObj,metrics,effects;
    private final float[] floats=new float[FLOATS.length],vector=new float[3];
    private final int[] fromFloats=new int[FLOATS.length],toFloats=new int[FLOATS.length];
    private final int[] fromVectors=new int[VECTORS.length],toVectors=new int[VECTORS.length];
    private Texture mirror,mask,slopes,net,plate;
    private RetailSubmap map;
    private Area area;
    private int cut=-1,source,program,fromColour,toColour,time;
    private long last;
    private double seconds;
    private boolean failed,reported,hidden;

    TownWater() throws ReflectiveOperationException, IOException {
        background=field(RetailSubmap.class,"backgroundTexture",Texture.class);
        plateObj=field(RetailSubmap.class,"backgroundObj",Obj.class);
        metrics=field(RetailSubmap.class,"envRenderMetrics_800cb710",EnvironmentRenderingMetrics24[].class);
        effects=field(RetailSubmap.class,"submapModel_800d4bf8",Model124.class);
        for(String line:text("old.txt").lines().toList()) {
            int[] a=java.util.Arrays.stream(line.trim().split("\\s+")).mapToInt(TownWater::num).toArray();
            old.computeIfAbsent(a[0],k->new ArrayList<>()).add(new Old(a[1],a[2],a[3],java.util.Arrays.copyOfRange(a,4,a.length)));
        }
        for(String line:text("foam.txt").lines().toList()) {
            var a=line.trim().split("\\s+");
            foam.put(num(a[0]),new float[]{real(a[1]),real(a[2]),real(a[3])});
        }
        for(String line:text("areas.txt").lines().toList()) {
            var a=line.trim().split("\\s+");
            Set<Integer> cutouts=new java.util.HashSet<>();
            for(int i=18;i<a.length;i++)cutouts.add(num(a[i]));
            areas.put(num(a[0]),new Area(num(a[1]),num(a[2]),num(a[3]),num(a[4]),num(a[5]),num(a[6]),num(a[7]),
                real(a[8]),(float)Math.toRadians(real(a[9])),real(a[10]),real(a[11]),real(a[12]),real(a[13]),
                real(a[14]),real(a[15]),real(a[16]),real(a[17]),cutouts));
        }
    }

    private static int num(String s){return Integer.parseInt(s);}
    private static float real(String s){return Float.parseFloat(s);}

    private static VarHandle field(Class<?> c,String name,Class<?> t)throws ReflectiveOperationException {
        return MethodHandles.privateLookupIn(c,MethodHandles.lookup()).findVarHandle(c,name,t);
    }

    private static String text(String name)throws IOException {
        try(var in=TownWater.class.getResourceAsStream("town/"+name)) {
            if(in==null)throw new IOException("Missing "+name);
            return new String(in.readAllBytes(),StandardCharsets.UTF_8);
        }
    }

    void enter(RetailSubmap entered) {
        leave();
        area=areas.get(entered.cut);
        if(area==null)return;
        cut=entered.cut;
        map=entered;
    }

    /** True while the reflections replace the older moving highlights on this cut. */
    boolean covers(int c) {
        return c==cut && mirror!=null && !failed && CONFIG.getConfig(WaterFXConfigs.HD_TOWN_WATER.get());
    }

    void tick() {
        refresh();
        if(map!=null&&hidden!=covers(cut))hide(!hidden);
    }

    /** The game's own water would run on top of the new one. Fog, light and spray in the same model stay. */
    private void hide(boolean on) {
        hidden=on;
        if(!on) {
            restore.forEach(Runnable::run);
            restore.clear();
            return;
        }
        var parts=((Model124)effects.get(map)).modelParts_00;
        if(parts==null||parts.length!=1||!(parts[0].tmd_08.getObj() instanceof TmdMeshObj obj))return;
        for(var o:old.getOrDefault(cut,List.of())) {
            if(parts[0].tmd_08.n_primitive_14!=o.primitives||o.slot>=obj.meshes.length)continue;
            Mesh mesh=obj.meshes[o.slot];
            float[] v=mesh.vertices();
            if(v.length!=o.vertices*VERTEX_SIZE)continue;
            float[] before=v.clone();
            for(int face:o.faces) {
                int corners=((int)v[face*VERTEX_SIZE+VERTEX_SIZE-1]&QUAD_FLAG)!=0?4:3;
                for(int i=face;i<face+corners;i++)v[i*VERTEX_SIZE]=v[i*VERTEX_SIZE+1]=v[i*VERTEX_SIZE+2]=0;
            }
            mesh.update();
            restore.add(()->{
                System.arraycopy(before,0,v,0,v.length);
                mesh.update();
            });
        }
    }

    private void refresh() {
        if(area==null||failed)return;
        if(!(currentEngineState_8004dd04 instanceof SMap)) {leave();return;}
        if(!CONFIG.getConfig(WaterFXConfigs.HD_TOWN_WATER.get()))return;
        if(!(ShaderManager.getShader(RenderEngine.STANDARD_SHADER) instanceof GlShader<?>)) {failed=true;return;}
        try {
            if(mirror==null) {
                mirror=image(area.art+"-mirror.jpg");
                mask=image(area.art+"-mask.png");
                slopes=image("slopes.png");
                net=foam.containsKey(cut)?image("foam.png"):slopes;
            }
        } catch(IOException|RuntimeException ex) {
            failed=true;
            LOG.warn("Town water unavailable on cut "+cut,ex);
            leave();
            return;
        }
        long now=System.nanoTime();
        if(last!=0)seconds=(seconds+Math.min(.1,(now-last)/1e9))%2310;
        last=now;

        // The map draws after this event, so swap the objects it will draw rather than its queue.
        plate=(Texture)background.get(map);
        if(plate==null)return;
        if((Obj)plateObj.get(map) instanceof MeshObj o&&!(o instanceof Surface))plateObj.set(map,new Surface(o));
        var pieces=(EnvironmentRenderingMetrics24[])metrics.get(map);
        if(plate.width<1000)return; // original art hides filler colours behind its cutouts, so those stay as they are
        for(var piece:pieces) {
            if(piece!=null&&piece.obj instanceof MeshObj o&&!(o instanceof Surface)&&cutout(o.name))piece.obj=new Surface(o);
        }
    }

    private boolean cutout(String name) {
        String prefix="CutoutTexture (index ";
        return name.startsWith(prefix)&&area.cutouts.contains(num(name.substring(prefix.length(),name.length()-1)));
    }

    private Texture image(String name)throws IOException {
        java.awt.image.BufferedImage im;
        try(var in=TownWater.class.getResourceAsStream("town/"+name)) {
            if(in==null)throw new IOException("Missing "+name);
            im=ImageIO.read(in);
        }
        int w=im.getWidth(),h=im.getHeight();
        int[] rgb=im.getRGB(0,0,w,h,null,0,w);
        var data=MemoryUtil.memAlloc(w*h*4);
        try {
            for(int c:rgb)data.put((byte)(c>>16)).put((byte)(c>>8)).put((byte)c).put((byte)255);
            data.flip();
            Texture t=Texture.create("Town water "+name,b->{
                b.data(data,w,h);
                b.minFilter(true);b.magFilter(true);
                if(name.equals("foam.png")) {b.wrapS(true);b.wrapT(true);b.generateMipmaps(true);b.maxAnisotropy(8);}
            });
            t.persistent=true;
            loaded.add(t);
            return t;
        } finally {MemoryUtil.memFree(data);}
    }

    void leave() {
        for(Texture t:loaded)t.delete();
        loaded.clear();
        mirror=mask=slopes=net=plate=null;
        map=null;
        restore.clear(); // the scene takes its model with it
        hidden=false;
        area=null;
        cut=-1;
        last=0;
        if(program!=0)glDeleteProgram(program);
        program=source=0;
    }

    private void draw(Mesh mesh,int start,int count) {
        if(plate==null||!covers(cut)) {mesh.draw(start,count);return;}
        int active=glGetInteger(GL_CURRENT_PROGRAM);
        if(active!=0&&(program==0||active!=source)) {
            try {
                prepare(active);
                if(!reported)LOG.info("WaterFX v04 town reflections active on cut {}",cut);
                reported=true;
            } catch(IOException|RuntimeException ex) {
                failed=true;
                LOG.warn("Town water kept the original plate",ex);
            }
        }
        if(failed||program==0) {mesh.draw(start,count);return;}
        for(int i=0;i<FLOATS.length;i++)if(toFloats[i]>=0)floats[i]=glGetUniformf(source,fromFloats[i]);
        try {
            glGetUniformfv(source,fromColour,vector);
            float r=vector[0],g=vector[1],b=vector[2];
            glUseProgram(program);
            glUniform3f(toColour,r,g,b);
            for(int i=0;i<FLOATS.length;i++)if(toFloats[i]>=0)glUniform1f(toFloats[i],floats[i]);
            for(int i=0;i<VECTORS.length;i++)if(toVectors[i]>=0) {
                glGetUniformfv(source,fromVectors[i],vector);
                glUniform2f(toVectors[i],vector[0],vector[1]);
            }
            glUniform1f(time,(float)seconds);
            mirror.use(2);
            mask.use(3);
            slopes.use(4);
            plate.use(5);
            net.use(6);
            mesh.draw(start,count);
        } finally {glUseProgram(source);}
    }

    private void prepare(int active)throws IOException {
        if(program!=0)glDeleteProgram(program);
        program=0;
        Path shaders=Path.of("gfx/shaders");
        String fragment=Files.readString(shaders.resolve("standard.fsh"));
        fragment=inject(fragment,"void main() {",text("town.glsl")+"\nvoid main() {");
        fragment=inject(fragment,"texture(tex24, vertUv + uvOffset)","sampleTown(texture(tex24, vertUv + uvOffset))");
        int made=glCreateProgram();
        try {
            attach(made,GL_VERTEX_SHADER,Files.readString(shaders.resolve("standard.vsh")));
            attach(made,GL_FRAGMENT_SHADER,fragment);
            glLinkProgram(made);
            if(glGetProgrami(made,GL_LINK_STATUS)==0)throw new IOException(glGetProgramInfoLog(made));
            int blocks=glGetProgrami(made,GL_ACTIVE_UNIFORM_BLOCKS);
            for(int i=0;i<blocks;i++) {
                int index=glGetUniformBlockIndex(active,glGetActiveUniformBlockName(made,i));
                if(index==GL_INVALID_INDEX)throw new IOException("Unknown shader block");
                glUniformBlockBinding(made,i,glGetActiveUniformBlocki(active,index,GL_UNIFORM_BLOCK_BINDING));
            }
            locate(active,made,FLOATS,fromFloats,toFloats);
            locate(active,made,VECTORS,fromVectors,toVectors);
            fromColour=glGetUniformLocation(active,"recolour");
            toColour=glGetUniformLocation(made,"recolour");
            time=glGetUniformLocation(made,"townTime");
            glUseProgram(made);
            String[] units={"tex24","tex15","townMirror","townMask","townSlopes","townPlate","townNet"};
            for(int i=0;i<units.length;i++)glUniform1i(glGetUniformLocation(made,units[i]),i);
            float w=area.w,h=area.h;
            glUniform4f(glGetUniformLocation(made,"townArea"),area.left/w,area.top/h,(area.right-area.left)/w,(area.bottom-area.top)/h);
            glUniform4f(glGetUniformLocation(made,"townView"),area.width,area.width*h/w,area.distance,area.pitch);
            glUniform4f(glGetUniformLocation(made,"townLight"),area.strength,area.lamps,area.waves,area.most);
            float[] white=foam.getOrDefault(cut,new float[3]);
            glUniform3f(glGetUniformLocation(made,"townFoam"),white[0],white[1],white[2]);
            glUniform3f(glGetUniformLocation(made,"townTint"),area.red,area.green,area.blue);
        } catch(IOException|RuntimeException ex) {
            glUseProgram(active);
            glDeleteProgram(made);
            throw ex;
        }
        glUseProgram(active);
        program=made;
        source=active;
    }

    private static String inject(String stage,String needle,String with)throws IOException {
        if(!stage.contains(needle))throw new IOException("Unknown shader interface: "+needle);
        return stage.replace(needle,with);
    }

    private static void attach(int program,int type,String stage)throws IOException {
        int shader=glCreateShader(type);
        try {
            glShaderSource(shader,stage);
            glCompileShader(shader);
            if(glGetShaderi(shader,GL_COMPILE_STATUS)==0)throw new IOException(glGetShaderInfoLog(shader));
            glAttachShader(program,shader);
        } finally {glDeleteShader(shader);}
    }

    private static void locate(int active,int made,String[] names,int[] from,int[] to)throws IOException {
        for(int i=0;i<names.length;i++) {
            from[i]=glGetUniformLocation(active,names[i]);
            to[i]=glGetUniformLocation(made,names[i]);
            if(to[i]>=0&&from[i]<0)throw new IOException("Missing uniform "+names[i]);
        }
    }

    private final class Surface extends MeshObj {
        private final MeshObj original;
        Surface(MeshObj original) {
            super(original.name,original.meshes,original.useBackfaceCulling());
            this.original=original;
        }
        @Override public void render(int layer,int start,int count) {draw(meshes[layer],start,count);}
        @Override public void render(Translucency mode,int layer,int start,int count) {
            if(meshes[layer].translucencyMode()==mode)draw(meshes[layer],start,count);
        }
        @Override public void delete() {
            super.delete();
            original.delete();
        }
        // The original releases the shared mesh.
        @Override protected void performDelete() {}
    }
}
