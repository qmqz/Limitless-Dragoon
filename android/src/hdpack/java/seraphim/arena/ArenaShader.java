package seraphim.arena;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static legend.game.android.ModGl.*;

/** A private program variant linked against the game's own active vertex and
 * geometry shaders. Never edits shader files, program state or shared meshes. */
final class ArenaShader {
    private record Parameter(int src, int dst, int components) {}
    private final List<Parameter> params = new ArrayList<>();
    private final float[] vec = new float[4];
    private int source, program, bounds, offsets, tracks, forest;
    private int patches, regions, tiles, palettes;
    private boolean disabled;
    private boolean drawVerified;
    private ArenaHD.Surface linked;

    boolean available() { return !disabled; }

    private void param(int count, String... names) {
        for(String name : names) {
            int from = glGetUniformLocation(source,name), to = glGetUniformLocation(program,name);
            if(from >= 0 && to >= 0) params.add(new Parameter(from,to,count));
        }
    }

    /** The shader holds the materials of every arena, and phones are too slow to pick between them for each pixel.
     * What is fixed for an arena becomes a constant, so the driver drops everything the arena doesn't use. */
    private static String specialise(String text, ArenaHD.Surface surface) {
        text = constant(text,"bool","forestStage","",String.valueOf(surface.id == 1));
        text = constant(text,"int","arenaTracks","",String.valueOf(surface.tracks.size()));
        text = constant(text,"int","sceneryCount","",String.valueOf(surface.patches));
        text = constant(text,"ivec4","arenaBounds","[10]",vectors(surface.bounds,40));
        text = constant(text,"ivec4","sceneryRegions","[32]",vectors(surface.regions,128));
        text = constant(text,"ivec4","sceneryTiles","[32]",vectors(surface.tiles,128));
        text = constant(text,"ivec4","sceneryPalettes","[32]",vectors(surface.palettes,128));
        for(int i = 0; i < 2; i++) {
            text = text.replace("texelFetch(arenaPage, ivec2(" + (250+i) + ", 255), 0).x",Integer.toUnsignedString(surface.tags[i]) + 'u');
        }
        if(surface.plain) {
            String slab = "highp vec3 slab(highp sampler2D src, highp vec2 p, inout highp vec2 dx, inout highp vec2 dy)\n{";
            if(!text.contains(slab)) throw new IllegalStateException("Missing " + slab);
            text = text.replace(slab,slab + "\n    return textureGrad(src, p, dx, dy).xyz;");
        }
        return text.replaceFirst("for \\(int (\\w+) = 0; \\1 < sceneryCount; \\1\\+\\+\\)","for (int $1 = nextScenery(-1, uv); $1 < sceneryCount; $1 = nextScenery($1, uv))")
            .replace("bool sceneryMaterial(",nextScenery(surface) + "\nbool sceneryMaterial(");
    }

    /** Fold the arena-fixed forest flag and stage tag into the vertex shader so the driver
     * eliminates dead per-stage branches, 7 texelFetch calls/vertex, and stage 026's mat4 inverse(). */
    private static String specialiseVertex(String text, ArenaHD.Surface surface) {
        String forestLine = "uniform bool forestStage;";
        if(text.contains(forestLine)) {
            text = text.replace(forestLine, "const bool forestStage = " + (surface.id == 1) + ';');
        }
        String tag = Integer.toUnsignedString(surface.tags[0]) + 'u';
        text = text.replace("texelFetch(arenaPage, ivec2(250, 255), 0).x", tag)
                   .replace("texelFetch(arenaPage, ivec2(250, 255), 0).r", tag);
        return text;
    }

    /** Going through the list of patches for every pixel takes longer than drawing the patch, this goes straight to the right one. */
    private static String nextScenery(ArenaHD.Surface surface) {
        String clut = legend.game.android.GlesCompat.geometryShaders ? "gVertClut" : "io_vertClut";
        var out = new StringBuilder("int nextScenery(int last, highp vec2 uv) {\n    int palette = (int(" + clut + ".y) - 240) * 4 + (int(" + clut + ".x) - 448) / 16;\n");
        for(int palette = 0; palette < 64; palette++) {
            var tests = new StringBuilder();
            for(int i = 0; i < surface.patches; i++) {
                if(surface.palettes[i*4] != palette) continue;
                int x = surface.regions[i*4], y = surface.regions[i*4+1];
                tests.append(String.format(Locale.ROOT,"        if(last < %d && all(greaterThanEqual(uv, vec2(%d.0, %d.0) - 0.0001)) && all(lessThanEqual(uv, vec2(%d.0, %d.0) + 0.0001))) return %d;\n",
                    i,x,y,x + surface.regions[i*4+2],y + surface.regions[i*4+3],i));
            }
            if(!tests.isEmpty()) out.append("    if(palette == ").append(palette).append(") {\n").append(tests).append("    }\n");
        }
        return out.append("    return sceneryCount;\n}\n").toString();
    }

    private static String constant(String text, String type, String name, String size, String value) {
        String line = "uniform " + type + ' ' + name + size + ';';
        if(!text.contains(line)) throw new IllegalStateException("Missing " + line);
        return text.replace(line,"const " + type + ' ' + name + size + " = " + value + ';');
    }

    private static String vectors(int[] values, int count) {
        var out = new StringBuilder("ivec4[").append(count/4).append("](");
        for(int i = 0; i < count; i += 4) {
            out.append(i == 0 ? "" : ", ").append("ivec4(");
            for(int k = 0; k < 4; k++) out.append(k == 0 ? "" : ", ").append(values != null && i+k < values.length ? values[i+k] : 0);
            out.append(')');
        }
        return out.append(')').toString();
    }

    void release() {
        if(program != 0) glDeleteProgram(program);
        program = 0;
        linked = null;
        params.clear();
    }

    private void link(int previous, ArenaHD.Surface surface) throws IOException {
        long started = System.nanoTime();
        release();
        source = previous;
        int[] shaders = new int[glGetProgrami(source,GL_ATTACHED_SHADERS)];
        if(shaders.length != 2 && shaders.length != 3) throw new IOException("Unsupported Battle TMD shader stages");
        boolean hasGeom = shaders.length == 3;
        String extraVaryings = hasGeom
            ? "smooth vec4 arenaPoint; smooth vec4 surfaceFrame; flat vec3 facet; smooth float arenaQ; smooth vec2 vertUv;"
            : "smooth vec4 arenaPoint; smooth vec4 surfaceFrame; smooth float arenaQ; smooth vec2 vertUv;";
        glGetAttachedShaders(source,(int[])null,shaders);
        int fragment = glCreateShader(GL_FRAGMENT_SHADER);
        int variant = glCreateProgram();
        int vertex = glCreateShader(GL_VERTEX_SHADER), geometry = hasGeom ? glCreateShader(GL_GEOMETRY_SHADER) : 0;
        try {
            String text = null;
            for(int stage : shaders) {
                int type = glGetShaderi(stage,GL_SHADER_TYPE);
                if(type == GL_FRAGMENT_SHADER) text = glGetShaderSource(stage);
                else {
                    boolean vs = type == GL_VERTEX_SHADER;
                    if(!vs && !hasGeom) continue;
                    int target = vs ? vertex : geometry;
                    String code = glGetShaderSource(stage).replace("smooth vec2 vertUv;", extraVaryings);
                    if(vs) {
                        try(var in=ArenaHD.resource("terrain.glsl")){
                            code=code.replace("void main() {","uniform bool forestStage; uniform usampler2D arenaPage;\nvoid main() {")
                                    .replace("  vs_out.vertUv = inUv;", "")
                                    .replace("  gl_Position = camera * t.model * pos;",new String(in.readAllBytes(),StandardCharsets.UTF_8)+"\n  gl_Position = camera * t.model * pos;");
                        }
                    } else code=code.replace("gs_out.vertUv =","vec3 aa=vs_out[0].arenaPoint.xyz/vs_out[0].arenaQ; vec3 bb=vs_out[2].arenaPoint.xyz/vs_out[2].arenaQ; vec3 cc=vs_out[4].arenaPoint.xyz/vs_out[4].arenaQ; gs_out.facet=abs(normalize(cross(bb-aa,cc-aa))); gs_out.arenaPoint = vs_out[i].arenaPoint; gs_out.surfaceFrame=vs_out[i].surfaceFrame; gs_out.arenaQ=vs_out[i].arenaQ; gs_out.vertUv =");
                    if(vs) code=code.replace("  vs_out.viewspaceZ = gl_Position.z;", """
                        vs_out.viewspaceZ = gl_Position.z;
                        vs_out.arenaQ=projectionMode==1 ? 1./max(1.,gl_Position.z) : 1.;
                        vs_out.arenaPoint*=vs_out.arenaQ;
                        vs_out.vertUv*=vs_out.arenaQ;
                        vs_out.surfaceFrame*=vs_out.arenaQ;
                        """);
                    if(vs) glShaderSource(target,code,src -> specialiseVertex(src,surface));
                    else glShaderSource(target,code);
                    glCompileShader(target);
                    if(glGetShaderi(target,GL_COMPILE_STATUS)==0) throw new IOException(glGetShaderInfoLog(target));
                    glAttachShader(variant,target);
                }
            }
            String origin = "void main() {";
            String sample = "outColour = clamp(outColour * texColour, 0.0, 1.0);";
            if(text == null || !text.contains(origin) || !text.contains(sample))
                throw new IOException("Unsupported Battle TMD material shader");
            try(var in = ArenaHD.resource("arena.glsl")) {
                var fn = new String(in.readAllBytes(),StandardCharsets.UTF_8);
                try(var extra=ArenaHD.resource("forest.glsl")){
                    fn+="\n"+new String(extra.readAllBytes(),StandardCharsets.UTF_8);
                }
                try(var extra=ArenaHD.resource("scenery.glsl")){
                    fn+="\n"+new String(extra.readAllBytes(),StandardCharsets.UTF_8);
                }
                try(var extra=ArenaHD.resource("mapping.glsl")){
                    fn+="\n"+new String(extra.readAllBytes(),StandardCharsets.UTF_8);
                }
                String zero = "if(texColour.a == 0 && texColour.r == 0 && texColour.g == 0 && texColour.b == 0)";
                if(!text.contains(zero)) throw new IOException("Missing Battle TMD visibility test");
                String facetDecl = hasGeom ? "" : "vec3 facet;\n";
                String facetInit = hasGeom ? "" : "\n  vec3 _fn = cross(dFdx(arenaPoint.xyz), dFdy(arenaPoint.xyz));\n  float _fl = length(_fn);\n  facet = _fl > 1e-6 ? abs(_fn / _fl) : vec3(0.0, 1.0, 0.0);";
                text = text.replace("smooth vec2 vertUv;", extraVaryings)
                    .replace(origin,"#define vertUv (vertUv/arenaQ)\n#define arenaPoint (arenaPoint/arenaQ)\n" + facetDecl + fn + "\n" + origin + facetInit)
                    .replace(zero,"bool painted = sceneryCount > 0 && sceneryMaterial(texColour);\n" +
                        "    bool remapped = painted || (forestStage && forestMaterial(texColour));\n" +
                        "    if(!painted && texColour.a == 0 && texColour.r == 0 && texColour.g == 0 && texColour.b == 0)")
                    .replace(sample,"if(!remapped) texColour.rgb = arenaColour(texColour.rgb); if(!forestStage) relief(texColour.rgb,painted);\n    " + sample);
                // Scenery coverage replaces the zero test only. Leave both STP passes intact.

            }
            glShaderSource(fragment,text,code -> specialise(code,surface));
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
            param(0,"tmdTranslucency","usePs1Depth","ctmdFlags");
            param(1,"modelIndex","discardTranslucency");
            param(2,"clutOverride","tpageOverride","uvOffset");
            param(3,"battleColour","recolour");
            bounds = glGetUniformLocation(program,"arenaBounds[0]");
            offsets = glGetUniformLocation(program,"arenaShift[0]");
            tracks = glGetUniformLocation(program,"arenaTracks");
            glUseProgram(program);
            glUniform1i(glGetUniformLocation(program,"tex24"),0);
            glUniform1i(glGetUniformLocation(program,"tex15"),1);
            glUniform1i(glGetUniformLocation(program,"arenaSheet"),2);
            glUniform1i(glGetUniformLocation(program,"arenaPage"),3);
            glUniform1i(glGetUniformLocation(program,"treeArt"),4);
            glUniform1i(glGetUniformLocation(program,"grassArt"),5);
            glUniform1i(glGetUniformLocation(program,"canopyArt"),6);
            glUniform1i(glGetUniformLocation(program,"sparseArt"),7);
            // Forest 001 and the general scenery atlas never share a stage.
            glUniform1i(glGetUniformLocation(program,"sceneryArt"),4);
            for(int i=0;i<4;i++)glUniform1i(glGetUniformLocation(program,"stone"+i),5+i);
            patches=glGetUniformLocation(program,"sceneryCount");
            regions=glGetUniformLocation(program,"sceneryRegions[0]");
            tiles=glGetUniformLocation(program,"sceneryTiles[0]");
            palettes=glGetUniformLocation(program,"sceneryPalettes[0]");
            forest=glGetUniformLocation(program,"forestStage");
            linked = surface;
            drawVerified = false;
            ArenaHD.LOG.info("Arena HD linked private battle material in {} ms",(System.nanoTime()-started)/1_000_000);
        } finally {
            glDeleteShader(fragment);glDeleteShader(vertex);
            if(geometry != 0) glDeleteShader(geometry);
            if(program == 0) glDeleteProgram(variant);
        }
    }

    int bind(ArenaHD.Surface surface) {
        if(disabled) return 0;
        int previous = glGetInteger(GL_CURRENT_PROGRAM);
        if(!drawVerified) glGetError(); // Clear pre-existing error before first draw check
        try {
            if(source != previous || program == 0 || linked != surface) link(previous,surface);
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
            if(tracks >= 0) glUniform1i(tracks,surface.tracks.size());
            if(!surface.tracks.isEmpty()) {
                if(bounds >= 0) glUniform4iv(bounds,surface.bounds);
                if(offsets >= 0) glUniform1iv(offsets,surface.offsets);
            }
            surface.sheet.use(2);
            surface.reference.use(3);
            if(forest >= 0) glUniform1i(forest,surface.id==1 ? 1 : 0);
            if(patches >= 0) glUniform1i(patches,surface.patches);
            if(surface.patches>0){
                if(regions >= 0) glUniform4iv(regions,surface.regions);
                if(tiles >= 0) glUniform4iv(tiles,surface.tiles);
                if(palettes >= 0) glUniform4iv(palettes,surface.palettes);
                surface.scenery.use(4);
            }
            for(int i=0;i<4;i++)if(surface.minerals[i]!=null)surface.minerals[i].use(i+5);
            if(surface.id==1){surface.tree.use(4);surface.grass.use(5);surface.canopy.use(6);surface.sparse.use(7);}
            return previous;
        } catch(RuntimeException | IOException ex) {
            glUseProgram(previous);
            disabled = true;
            ArenaHD.LOG.error("Arena HD retained retail surface shader",ex);
            return 0;
        }
    }

    /** Some phone drivers accept the shader and then refuse to draw with it, which would leave the arena blank.
     * Returns false if this draw failed and has to be done again with the game's own shader. */
    boolean restore(int previous) {
        if(previous == 0) return true;
        int error = drawVerified ? 0 : glGetError();
        glUseProgram(previous);
        if(error == 0) {
            drawVerified = true;
            return true;
        }
        disabled = true;
        ArenaHD.LOG.error("Arena HD retained retail surface, draw error {}",error);
        return false;
    }
}
