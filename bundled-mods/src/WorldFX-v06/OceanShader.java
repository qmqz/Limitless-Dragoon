package seraphim.world;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import legend.core.renderer.Mesh;
import legend.core.renderer.RenderEngine;
import legend.core.renderer.ShaderManager;
import legend.core.renderer.opengl.GlShader;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import static org.lwjgl.opengl.GL11C.glGetInteger;
import static org.lwjgl.opengl.GL20C.*;
import static org.lwjgl.opengl.GL31C.*;
import static org.lwjgl.opengl.GL32C.GL_GEOMETRY_SHADER;

/** Extends the TMD stages with map-local position and eye position. */
final class OceanShader {
    private static final Logger LOG=LogManager.getLogger(OceanShader.class);
    private static final String[] FLOAT_UNIFORMS={"modelIndex","discardTranslucency"};
    private static final String[] INT_UNIFORMS={"usePs1Depth","tmdTranslucency"};
    private final int[] sourceFloats=new int[FLOAT_UNIFORMS.length];
    private final int[] targetFloats=new int[FLOAT_UNIFORMS.length];
    private final int[] sourceInts=new int[INT_UNIFORMS.length];
    private final int[] targetInts=new int[INT_UNIFORMS.length];
    private final float[] colour=new float[3];
    private int source,program,sourceColour,targetColour,phase,reflectionViewport;
    private boolean failed;

    boolean available() {
        return !failed && ShaderManager.getShader(RenderEngine.TMD_SHADER) instanceof GlShader<?>;
    }

    void draw(Mesh mesh,int start,int count,float time,OceanReflection reflection) {
        int active=glGetInteger(GL_CURRENT_PROGRAM);
        if(!failed && active!=0 && active!=source) {
            delete();
            try {
                prepare(active);
                LOG.info("WorldFX v06 ocean shader active");
            } catch(IOException | RuntimeException ex) {
                delete();
                failed=true;
                LOG.warn("WorldFX using legacy ocean material",ex);
            }
        }
        if(program==0 || active!=source) {
            mesh.draw(start,count);
            return;
        }
        boolean reflected=reflectionViewport>=0&&reflection.render(active,mesh.vertices()[1]);
        glGetUniformfv(source,sourceColour,colour);
        try {
            glUseProgram(program);
            for(int i=0;i<targetFloats.length;i++) {
                if(targetFloats[i]>=0)glUniform1f(targetFloats[i],glGetUniformf(source,sourceFloats[i]));
            }
            for(int i=0;i<targetInts.length;i++) {
                if(targetInts[i]>=0)glUniform1i(targetInts[i],glGetUniformi(source,sourceInts[i]));
            }
            glUniform3f(targetColour,colour[0],colour[1],colour[2]);
            glUniform1f(phase,time);
            if(reflected) {
                reflection.beginSample(reflectionViewport);
                try {mesh.draw(start,count);}
                finally {reflection.endSample();}
            } else {
                glUniform4f(reflectionViewport,0,0,0,0);
                mesh.draw(start,count);
            }
        } finally {glUseProgram(source);}
    }

    private void prepare(int active)throws IOException {
        boolean hasGeom=glGetProgrami(active,GL_ATTACHED_SHADERS)==3;
        Path shaders=Path.of("gfx/shaders");
        String posOut=hasGeom?"oceanLocalPosition":"oceanPosition";
        String eyeOut=hasGeom?"oceanLocalEye":"oceanEye";
        String vertex=inject(Files.readString(shaders.resolve("tmd.vsh")),"void main() {",
            "out vec3 "+posOut+";\nflat out vec3 "+eyeOut+";\nvoid main() {\n");
        String transform="gl_Position = camera * t.model * pos;";
        vertex=inject(vertex,transform,transform+"\n  "+posOut+" = pos.xyz;\n  "+eyeOut+" = inverse(camera * t.model)[3].xyz;\n");
        String fragment=Files.readString(shaders.resolve("tmd.fsh"));
        try(var in=OceanShader.class.getResourceAsStream("ocean.glsl")) {
            if(in==null)throw new IOException("Missing ocean shader");
            String ocean=new String(in.readAllBytes(),StandardCharsets.UTF_8);
            ocean=inject(ocean,"vec4 sampleOcean() {",OceanReflection.SAMPLER+"\nvec4 sampleOcean() {");
            fragment=inject(fragment,"void main() {",ocean+"\nvoid main() {");
            fragment=inject(fragment,"texture(tex24, vertUv + uvOffset)","sampleOcean()");
        }
        program=glCreateProgram();
        attach(program,GL_VERTEX_SHADER,vertex);
        if(hasGeom) {
            String geometry=inject(Files.readString(shaders.resolve("tmd.gsh")),"void emit(int, float);", """
                in vec3 oceanLocalPosition[];
                flat in vec3 oceanLocalEye[];
                out vec3 oceanPosition;
                flat out vec3 oceanEye;
                void emit(int, float);
                """);
            geometry=inject(geometry,"EmitVertex();", """
                oceanPosition = oceanLocalPosition[i];
                oceanEye = oceanLocalEye[i];
                EmitVertex();
                """);
            attach(program,GL_GEOMETRY_SHADER,geometry);
        }
        attach(program,GL_FRAGMENT_SHADER,fragment);
        link(program,active);

        locate(active,FLOAT_UNIFORMS,sourceFloats,targetFloats);
        locate(active,INT_UNIFORMS,sourceInts,targetInts);
        sourceColour=glGetUniformLocation(active,"recolour");
        targetColour=glGetUniformLocation(program,"recolour");
        phase=glGetUniformLocation(program,"oceanPhase");
        reflectionViewport=glGetUniformLocation(program,"oceanSceneViewport");
        try {
            glUseProgram(program);
            glUniform1i(glGetUniformLocation(program,"tex24"),0);
            glUniform1i(glGetUniformLocation(program,"tex15"),1);
            glUniform1i(glGetUniformLocation(program,"oceanCoast"),2);
            glUniform1i(glGetUniformLocation(program,"oceanSlopes"),3);
            OceanReflection.sampler(program);
        } finally {glUseProgram(active);}
        source=active;
    }

    static void link(int program,int active)throws IOException {
        glLinkProgram(program);
        if(glGetProgrami(program,GL_LINK_STATUS)==0)throw new IOException(glGetProgramInfoLog(program));

        int blocks=glGetProgrami(program,GL_ACTIVE_UNIFORM_BLOCKS);
        for(int i=0;i<blocks;i++) {
            String name=glGetActiveUniformBlockName(program,i);
            int index=glGetUniformBlockIndex(active,name);
            if(index==GL_INVALID_INDEX)throw new IOException("Missing TMD block "+name);
            glUniformBlockBinding(program,i,glGetActiveUniformBlocki(active,index,GL_UNIFORM_BLOCK_BINDING));
        }
    }

    static String inject(String stage,String needle,String replacement)throws IOException {
        if(!stage.contains(needle))throw new IOException("Unknown TMD shader interface: "+needle);
        return stage.replace(needle,replacement);
    }

    static void attach(int program,int type,String stage)throws IOException {
        int shader=glCreateShader(type);
        try {
            glShaderSource(shader,stage);
            glCompileShader(shader);
            if(glGetShaderi(shader,GL_COMPILE_STATUS)==0)throw new IOException(glGetShaderInfoLog(shader));
            glAttachShader(program,shader);
        } finally {glDeleteShader(shader);}
    }

    private void locate(int active,String[] names,int[] from,int[] to)throws IOException {
        for(int i=0;i<names.length;i++) {
            from[i]=glGetUniformLocation(active,names[i]);
            to[i]=glGetUniformLocation(program,names[i]);
            if(to[i]>=0 && from[i]<0)throw new IOException("Missing TMD uniform "+names[i]);
        }
    }

    void delete() {
        if(program!=0)glDeleteProgram(program);
        source=program=0;
    }
}
