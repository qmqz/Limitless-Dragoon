package seraphim.menudetails;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static legend.game.android.ModGl.*;

/** A private program variant linked against the game's own active vertex and
 * geometry shaders. Never edits shader files, program state or shared meshes. */
final class FireShader {
    private record Parameter(int src, int dst, int components) {}
    private final List<Parameter> params = new ArrayList<>();
    private final float[] vec = new float[4];
    private int source, program;
    private boolean disabled;

    void release() { if(program!=0) glDeleteProgram(program); source=program=0; }
    boolean available() { return !disabled; }

    private void param(int count, String... names) {
        for(String name : names) {
            int from = glGetUniformLocation(source,name), to = glGetUniformLocation(program,name);
            if(from >= 0 && to >= 0) params.add(new Parameter(from,to,count));
        }
    }

    private void link(int previous) throws IOException {
        if(program != 0) glDeleteProgram(program);
        program = 0;
        source = previous;
        int[] shaders = new int[glGetProgrami(source,GL_ATTACHED_SHADERS)];
        if(shaders.length != 2 && shaders.length != 3) throw new IOException("Unsupported title TMD shader stages");
        glGetAttachedShaders(source,(int[])null,shaders);
        int fragment = glCreateShader(GL_FRAGMENT_SHADER);
        int variant = glCreateProgram();
        try {
            String text = null;
            for(int stage : shaders) {
                if(glGetShaderi(stage,GL_SHADER_TYPE) == GL_FRAGMENT_SHADER) text = glGetShaderSource(stage);
                else glAttachShader(variant,stage);
            }
            String origin = "void main() {";
            String sample = "// Discard if (0, 0, 0)";
            if(text == null || !text.contains(origin) || !text.contains(sample))
                throw new IOException("Unsupported title TMD material shader");
            try(var in = Stock.resource("fire.glsl")) {
                var fn = new String(in.readAllBytes(),StandardCharsets.UTF_8);
                text = text.replace(origin,fn + "\n" + origin)
                    .replace(sample,"texColour = sampleFire(texColour);\n    " + sample);
            }
            glShaderSource(fragment,text);
            glCompileShader(fragment);
            if(glGetShaderi(fragment,GL_COMPILE_STATUS) == 0) throw new IOException(glGetShaderInfoLog(fragment));
            glAttachShader(variant,fragment);
            glLinkProgram(variant);
            if(glGetProgrami(variant,GL_LINK_STATUS) == 0) throw new IOException(glGetProgramInfoLog(variant));
            for(String name : List.of("transforms","transforms2","lighting","projectionInfo","scissor","clutAnimation")) {
                int block = glGetUniformBlockIndex(source,name), dest = glGetUniformBlockIndex(variant,name);
                if(block < 0 || dest < 0) throw new IOException("Missing uniform block " + name);
                glUniformBlockBinding(variant,dest,glGetActiveUniformBlocki(source,block,GL_UNIFORM_BLOCK_BINDING));
            }
            program = variant;
            params.clear();
            param(0,"tmdTranslucency","usePs1Depth");
            param(1,"modelIndex","discardTranslucency");
            param(2,"clutOverride","tpageOverride","uvOffset");
            param(3,"recolour");
            glUseProgram(program);
            glUniform1i(glGetUniformLocation(program,"tex24"),0);
            glUniform1i(glGetUniformLocation(program,"tex15"),1);
        } finally {
            glDeleteShader(fragment);
            if(program == 0) glDeleteProgram(variant);
        }
    }

    int bind() {
        if(disabled) return 0;
        int previous = glGetInteger(GL_CURRENT_PROGRAM);
        try {
            if(source != previous || program == 0) link(previous);
            else glUseProgram(program);
            // These are draw-local, including per-part lighting index and
            // opaque/translucent pass. All uniform buffers remain shared.
            for(var p : params) {
                switch(p.components) {
                    case 0 -> glUniform1i(p.dst,glGetUniformi(source,p.src));
                    case 1 -> glUniform1f(p.dst,glGetUniformf(source,p.src));
                    case 2 -> { glGetUniformfv(source,p.src,vec); glUniform2f(p.dst,vec[0],vec[1]); }
                    case 3 -> { glGetUniformfv(source,p.src,vec); glUniform3f(p.dst,vec[0],vec[1],vec[2]); }
                }
            }
            return previous;
        } catch(RuntimeException | IOException ex) {
            glUseProgram(previous);
            disabled = true;
            System.err.println("MenuDetails retaining native title mask. "+ex);
            return 0;
        }
    }

    void restore(int previous) {
        if(previous != 0) glUseProgram(previous);
    }
}


