package seraphim.water;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import legend.core.renderer.Mesh;
import legend.core.renderer.RenderEngine;
import legend.core.renderer.ShaderManager;
import legend.core.renderer.ShaderUniformBuffer;
import legend.core.renderer.Texture;
import legend.core.renderer.opengl.GlShader;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import static org.lwjgl.opengl.GL11C.glGetInteger;
import static org.lwjgl.opengl.GL20C.*;
import static org.lwjgl.opengl.GL31C.*;
import static org.lwjgl.opengl.GL32C.GL_GEOMETRY_SHADER;

/** A private fragment stage for the routed surfaces. No global shader files
 *  or engine programs are modified. Use the active game's linked stages for
 *  camera, ordering and depth, and restore its program after the water draw.
 */
final class ReflectionPass {
    private static final Logger LOG=LogManager.getLogger(ReflectionPass.class);
    private int source, program, phase;
    private int fromModel, fromDepth, fromColour, fromDiscard;
    private int toModel, toDepth, toColour;
    private final float[] colour=new float[3];
    private boolean fallback;

    boolean render(Texture[] textures,int[] column,Mesh[] surfaces,double[] offset,float strength) {
        if(fallback || !(ShaderManager.getShader(RenderEngine.TMD_SHADER) instanceof GlShader<?>)) return false;
        int active=glGetInteger(GL_CURRENT_PROGRAM);
        if(active==0) return false;
        if(active!=source || program==0) {
            delete();
            try {
                prepare(active);
                LOG.info("WaterFX v04 reflection pass active");
            } catch(IOException | RuntimeException ex) {
                delete();
                LOG.warn("WaterFX using single-current fallback",ex);
                fallback=true;
                return false;
            }
        }
        // Water is always translucent. The engine also visits the same
        // textured TMD in its opaque pass. Do not write colour or depth there.
        if(glGetUniformf(source,fromDiscard)==1f) return true;
        glGetUniformfv(source,fromColour,colour);
        try {
            glUseProgram(program);
            glUniform1f(toModel,glGetUniformf(source,fromModel));
            glUniform1i(toDepth,glGetUniformi(source,fromDepth));
            glUniform3f(toColour,colour[0]*strength,colour[1]*strength,colour[2]*strength);
            for(int k=0;k<2;k++) if(surfaces[k]!=null) {
                textures[column[k]].use(0);
                glUniform1f(phase,(float)(offset[k]/56.0));
                surfaces[k].draw();
            }
        } finally { glUseProgram(source); }
        return true;
    }

    private static int uniform(int id,String name) throws IOException {
        int location=glGetUniformLocation(id,name);
        if(location<0) throw new IOException("Missing TMD uniform "+name);
        return location;
    }

    private void bind(String name,int binding) {
        int index=glGetUniformBlockIndex(program,name);
        if(index!=GL_INVALID_INDEX) glUniformBlockBinding(program,index,binding);
    }

    private void prepare(int active) throws IOException {
        source=active;
        fromModel=uniform(source,"modelIndex");
        fromColour=uniform(source,"recolour");
        fromDepth=uniform(source,"usePs1Depth");
        fromDiscard=uniform(source,"discardTranslucency");
        // Reuse only the active game's fragment interface and projection code.
        String base=Files.readString(Path.of("gfx/shaders/tmd.fsh"));
        int end=base.indexOf("bool translucent =");
        if(end<0 || !base.startsWith("#version 330") || !base.contains("in GS_OUT"))
            throw new IOException("Unknown TMD fragment interface");
        String body;
        try(var in=ReflectionPass.class.getResourceAsStream("reflection.glsl")) {
            if(in==null) throw new IOException("Missing reflection shader");
            body=new String(in.readAllBytes(),StandardCharsets.UTF_8);
        }
        String fragment=base.substring(0,end).replace("void main() {","uniform float phase;\nvoid main() {")+body;
        program=glCreateProgram();
        int[] ids=new int[glGetProgrami(source,GL_ATTACHED_SHADERS)];
        if(ids.length==0) throw new IOException("Engine stages are unavailable");
        glGetAttachedShaders(source,(int[])null,ids);
        for(int shader:ids) {
            int stage=glGetShaderi(shader,GL_SHADER_TYPE);
            if(stage==GL_VERTEX_SHADER || stage==GL_GEOMETRY_SHADER) glAttachShader(program,shader);
        }
        int fs=glCreateShader(GL_FRAGMENT_SHADER);
        try {
            glShaderSource(fs,fragment);
            glCompileShader(fs);
            if(glGetShaderi(fs,GL_COMPILE_STATUS)==0) throw new IOException(glGetShaderInfoLog(fs));
            glAttachShader(program,fs);
            glLinkProgram(program);
            if(glGetProgrami(program,GL_LINK_STATUS)==0) throw new IOException(glGetProgramInfoLog(program));
        } finally {glDeleteShader(fs);}
        bind("transforms",ShaderUniformBuffer.TRANSFORM);
        bind("transforms2",ShaderUniformBuffer.TRANSFORM2);
        bind("lighting",ShaderUniformBuffer.LIGHTING);
        bind("projectionInfo",ShaderUniformBuffer.PROJECTION_INFO);
        bind("scissor",ShaderUniformBuffer.SCISSOR);
        bind("clutAnimation",ShaderUniformBuffer.CLUT_ANIMATION);
        phase=uniform(program,"phase");
        toModel=uniform(program,"modelIndex");
        toColour=uniform(program,"recolour");
        toDepth=uniform(program,"usePs1Depth");
        // tex24 uses sampler unit 0, which is the linked program's default.
    }

    void delete(){
        if(program!=0) glDeleteProgram(program);
        program=source=0;
    }
}
