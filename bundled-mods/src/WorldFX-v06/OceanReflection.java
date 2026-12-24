package seraphim.world;

import java.io.IOException;
import java.lang.invoke.VarHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import legend.core.renderer.MeshObj;
import legend.core.renderer.QueuedModel;
import legend.core.renderer.RenderBatch;
import legend.core.renderer.Texture;
import legend.core.renderer.opengl.GlTexture;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;

import static legend.core.GameEngine.GPU;
import static org.lwjgl.opengl.GL11C.*;
import static org.lwjgl.opengl.GL12C.GL_CLAMP_TO_EDGE;
import static org.lwjgl.opengl.GL13C.*;
import static org.lwjgl.opengl.GL14C.GL_DEPTH_COMPONENT24;
import static org.lwjgl.opengl.GL20C.*;
import static org.lwjgl.opengl.GL30C.*;
import static org.lwjgl.opengl.GL32C.GL_GEOMETRY_SHADER;

/** Mirrors the queued map scenery in the water plane using the game's projection and materials. */
final class OceanReflection {
    private static final Logger LOG=LogManager.getLogger(OceanReflection.class);
    private static final boolean ENABLED=Boolean.parseBoolean(System.getProperty("worldfx.reflections","true"));
    private static final int UNIT=4;
    private static final float[] CLEAR_COLOUR={0,0,0,0}, CLEAR_DEPTH={1};
    static final String SAMPLER="""
        uniform sampler2D oceanScene;
        uniform vec4 oceanSceneViewport;

        vec3 oceanReflection(vec3 sky, vec2 slope, float coast, inout float fresnel) {
            if(oceanSceneViewport.z == 0.0) return sky;
            vec2 uv = (gl_FragCoord.xy - oceanSceneViewport.xy) / oceanSceneViewport.zw;
            vec2 screenSlope = vec2(dot(slope, normalize(dFdx(oceanPosition.xz))),
                                    dot(slope, normalize(dFdy(oceanPosition.xz))));
            uv += screenSlope * vec2(0.058, 0.066) * smoothstep(1.5, 12.0, coast);
            if(any(lessThan(uv, vec2(0))) || any(greaterThan(uv, vec2(1)))) return sky;
            vec4 scenery = texture(oceanScene, uv);
            float coverage = scenery.a;
            if(coverage < 0.004) return sky;
            fresnel = max(fresnel, 0.18 * coverage);
            vec3 colour = pow(clamp(scenery.rgb / coverage, 0.0, 1.0), vec3(2.2));
            return mix(sky, colour, coverage);
        }
        """;

    private final ArrayList<QueuedModel<?,?>> scenery=new ArrayList<>();
    private final Matrix4f oceanInverse=new Matrix4f(), mirror=new Matrix4f();
    private final Matrix4f relative=new Matrix4f(), reflected=new Matrix4f();
    private final float[] matrix=new float[16];
    private final int[] viewport=new int[4];
    private VarHandle obj, transforms, textures, textureId, colour, uvOffset, clut, tpage, start, count;
    private QueuedModel<?,?> water;
    private int source, program, model, clip, recolour, uv, clutOverride, tpageOverride;
    private int fbo, target, depth, width, height, sampleBinding, sampleActive;
    private boolean failed, logged;

    void capture(RenderBatch batch,QueuedModel<?,?> ocean,int region,VarHandle object) {
        if(!ENABLED||failed)return;
        obj=object;
        water=ocean;
        scenery.clear();
        String prefix="Map model DRGN0/"+(5705+region)+" obj ";
        for(int i=0;i<batch.modelPool.size();i++) {
            var q=batch.modelPool.get(i);
            if(q==water||!(obj.get(q) instanceof MeshObj land)||!land.name.startsWith(prefix))continue;
            int part=Integer.parseInt(land.name.substring(prefix.length()));
            // The animated Tiberoan sky geometry is drawn as map parts.
            if(part==0||region==2&&((part>=2&&part<9)||(part>=15&&part<17)))continue;
            scenery.add(q);
        }
    }

    boolean render(int active,float waterY) {
        if(!ENABLED||failed||water==null||scenery.isEmpty())return false;
        try {
            if(program==0||source!=active) {
                deleteProgram();
                prepare(active);
            }
            glGetIntegerv(GL_VIEWPORT,viewport);
            if(viewport[2]<2||viewport[3]<2)return false;
            drawScene(active,waterY);
            if(!logged) {
                LOG.info("WorldFX planar scenery reflection active");
                logged=true;
            }
            return true;
        } catch(IOException|ReflectiveOperationException|RuntimeException ex) {
            delete();
            failed=true;
            LOG.warn("WorldFX using sky-only ocean reflections",ex);
            return false;
        }
    }

    private void drawScene(int active,float waterY) {
        int previousFbo=glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        int previousVao=glGetInteger(GL_VERTEX_ARRAY_BINDING);
        int depthFunc=glGetInteger(GL_DEPTH_FUNC),front=glGetInteger(GL_FRONT_FACE);
        boolean depthWrite=glGetBoolean(GL_DEPTH_WRITEMASK),depthTest=glIsEnabled(GL_DEPTH_TEST);
        boolean cull=glIsEnabled(GL_CULL_FACE),blend=glIsEnabled(GL_BLEND),scissor=glIsEnabled(GL_SCISSOR_TEST);
        int activeTexture=glGetInteger(GL_ACTIVE_TEXTURE);
        int old0=binding(0),old1=binding(1),oldTarget=binding(UNIT);
        try {
            resize();
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER,fbo);
            glViewport(0,0,width,height);
            setEnabled(GL_SCISSOR_TEST,false);
            setEnabled(GL_BLEND,false);
            setEnabled(GL_DEPTH_TEST,true);
            glDepthMask(true);
            glDepthFunc(GL_LESS);
            glFrontFace(front==GL_CCW?GL_CW:GL_CCW);
            glClearBufferfv(GL_COLOR,0,CLEAR_COLOUR);
            glClearBufferfv(GL_DEPTH,0,CLEAR_DEPTH);
            glUseProgram(program);
            Matrix4f oceanModel=(Matrix4f)transforms.get(water);
            oceanModel.invertAffine(oceanInverse);
            mirror.set(oceanModel).translate(0,2*waterY,0).scale(1,-1,1);
            for(var q:scenery)drawPart(q,waterY);
        } finally {
            glUseProgram(active);
            bindTexture(0,old0);
            bindTexture(1,old1);
            bindTexture(UNIT,oldTarget);
            glActiveTexture(activeTexture);
            glBindVertexArray(previousVao);
            glFrontFace(front);
            glDepthFunc(depthFunc);
            glDepthMask(depthWrite);
            setEnabled(GL_DEPTH_TEST,depthTest);
            setEnabled(GL_CULL_FACE,cull);
            setEnabled(GL_BLEND,blend);
            setEnabled(GL_SCISSOR_TEST,scissor);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER,previousFbo);
            glViewport(viewport[0],viewport[1],viewport[2],viewport[3]);
        }
    }

    private void drawPart(QueuedModel<?,?> q,float waterY) {
        if(!(obj.get(q) instanceof MeshObj land))return;
        oceanInverse.mul((Matrix4f)transforms.get(q),relative);
        mirror.mul(relative,reflected);
        glUniformMatrix4fv(model,false,reflected.get(matrix));
        glUniform4f(clip,relative.m01(),relative.m11(),relative.m21(),relative.m31()-waterY);
        var tint=(Vector3f)colour.get(q);
        glUniform3f(recolour,tint.x,tint.y,tint.z);
        uniformVector(uv,(Vector2f)uvOffset.get(q));
        uniformVector(clutOverride,(Vector2f)clut.get(q));
        uniformVector(tpageOverride,(Vector2f)tpage.get(q));
        Texture[] material=(Texture[])textures.get(q);
        bindTexture(0,textureName(material[0]));
        bindTexture(1,textureName(material[1]!=null?material[1]:GPU.vramTexture15));
        int first=(int)start.get(q),vertices=(int)count.get(q);
        for(var mesh:land.meshes) {
            setEnabled(GL_CULL_FACE,!mesh.translucent()&&land.useBackfaceCulling());
            mesh.draw(first,vertices);
        }
    }

    private void resize() {
        float scale=Math.min(.5f,2048f/Math.max(viewport[2],viewport[3]));
        int w=Math.max(1,(int)(viewport[2]*scale)),h=Math.max(1,(int)(viewport[3]*scale));
        if(fbo!=0&&w==width&&h==height)return;
        deleteTarget();
        width=w;
        height=h;
        target=glGenTextures();
        bindTexture(UNIT,target);
        glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,w,h,0,GL_RGBA,GL_UNSIGNED_BYTE,0L);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
        int oldRenderbuffer=glGetInteger(GL_RENDERBUFFER_BINDING);
        depth=glGenRenderbuffers();
        try {
            glBindRenderbuffer(GL_RENDERBUFFER,depth);
            glRenderbufferStorage(GL_RENDERBUFFER,GL_DEPTH_COMPONENT24,w,h);
        } finally {glBindRenderbuffer(GL_RENDERBUFFER,oldRenderbuffer);}
        fbo=glGenFramebuffers();
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER,fbo);
        glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,target,0);
        glFramebufferRenderbuffer(GL_DRAW_FRAMEBUFFER,GL_DEPTH_ATTACHMENT,GL_RENDERBUFFER,depth);
        if(glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER)!=GL_FRAMEBUFFER_COMPLETE)
            throw new IllegalStateException("Incomplete ocean reflection framebuffer");
    }

    private void prepare(int active)throws IOException,ReflectiveOperationException {
        transforms=WorldFX.field(QueuedModel.class,"transforms",Matrix4f.class);
        textures=WorldFX.field(QueuedModel.class,"textures",Texture[].class);
        textureId=WorldFX.field(GlTexture.class,"id",int.class);
        colour=WorldFX.field(QueuedModel.class,"colour",Vector3f.class);
        uvOffset=WorldFX.field(QueuedModel.class,"uvOffset",Vector2f.class);
        clut=WorldFX.field(QueuedModel.class,"clutOverride",Vector2f.class);
        tpage=WorldFX.field(QueuedModel.class,"tpageOverride",Vector2f.class);
        start=WorldFX.field(QueuedModel.class,"startVertex",int.class);
        count=WorldFX.field(QueuedModel.class,"vertexCount",int.class);

        boolean hasGeom=glGetProgrami(active,GL_ATTACHED_SHADERS)==3;
        Path shaders=Path.of("gfx/shaders");
        String yOut=hasGeom?"reflectionLocalY":"reflectionY";
        String vertex=OceanShader.inject(Files.readString(shaders.resolve("tmd.vsh")),"void main() {",
            "uniform mat4 reflectionModel;\nuniform vec4 reflectionClip;\nout float "+yOut+";\nvoid main() {\n");
        vertex=OceanShader.inject(vertex,"ModelTransforms t = modelTransforms[int(modelIndex)];",
            "ModelTransforms t = ModelTransforms(reflectionModel, vec4(0));\n  "+yOut+" = dot(reflectionClip, pos);\n");
        String fragment=OceanShader.inject(Files.readString(shaders.resolve("tmd.fsh")),"void main() {", """
            in float reflectionY;
            void main() {
              if(reflectionY > 0.0) discard;
            """);
        fragment=OceanShader.inject(fragment,"if(gl_FragCoord.x < scissorX", "if(false && (gl_FragCoord.x < scissorX");
        fragment=OceanShader.inject(fragment,"gl_FragCoord.y >= scissorY + scissorH) {",
            "gl_FragCoord.y >= scissorY + scissorH)) {");
        fragment=OceanShader.inject(fragment,"outColour.a = 0.5;","outColour.a = 1.0;");
        program=glCreateProgram();
        OceanShader.attach(program,GL_VERTEX_SHADER,vertex);
        if(hasGeom) {
            String geometry=OceanShader.inject(Files.readString(shaders.resolve("tmd.gsh")),"void emit(int, float);", """
                in float reflectionLocalY[];
                out float reflectionY;
                void emit(int, float);
                """);
            geometry=OceanShader.inject(geometry,"EmitVertex();","reflectionY = reflectionLocalY[i];\n  EmitVertex();");
            OceanShader.attach(program,GL_GEOMETRY_SHADER,geometry);
        }
        OceanShader.attach(program,GL_FRAGMENT_SHADER,fragment);
        OceanShader.link(program,active);
        model=glGetUniformLocation(program,"reflectionModel");
        clip=glGetUniformLocation(program,"reflectionClip");
        recolour=glGetUniformLocation(program,"recolour");
        uv=glGetUniformLocation(program,"uvOffset");
        clutOverride=glGetUniformLocation(program,"clutOverride");
        tpageOverride=glGetUniformLocation(program,"tpageOverride");
        try {
            glUseProgram(program);
            glUniform1i(glGetUniformLocation(program,"tex24"),0);
            glUniform1i(glGetUniformLocation(program,"tex15"),1);
            glUniform1f(glGetUniformLocation(program,"discardTranslucency"),1);
        } finally {glUseProgram(active);}
        source=active;
    }

    void beginSample(int viewportUniform) {
        sampleActive=glGetInteger(GL_ACTIVE_TEXTURE);
        sampleBinding=binding(UNIT);
        bindTexture(UNIT,target);
        glUniform4f(viewportUniform,viewport[0],viewport[1],viewport[2],viewport[3]);
    }

    void endSample() {
        bindTexture(UNIT,sampleBinding);
        glActiveTexture(sampleActive);
    }

    static void sampler(int program) {
        glUniform1i(glGetUniformLocation(program,"oceanScene"),UNIT);
    }

    private static void uniformVector(int uniform,Vector2f value) {
        glUniform2f(uniform,value.x,value.y);
    }

    private static void setEnabled(int capability,boolean enabled) {
        if(enabled)glEnable(capability);
        else glDisable(capability);
    }

    private int textureName(Texture texture) {
        return texture instanceof GlTexture?(int)textureId.get(texture):0;
    }

    // Restore raw bindings before returning so the engine's texture cache remains valid.
    private static int binding(int unit) {
        glActiveTexture(GL_TEXTURE0+unit);
        return glGetInteger(GL_TEXTURE_BINDING_2D);
    }

    private static void bindTexture(int unit,int texture) {
        glActiveTexture(GL_TEXTURE0+unit);
        glBindTexture(GL_TEXTURE_2D,texture);
    }

    private void deleteProgram() {
        if(program!=0)glDeleteProgram(program);
        source=program=0;
    }

    private void deleteTarget() {
        if(fbo!=0)glDeleteFramebuffers(fbo);
        if(depth!=0)glDeleteRenderbuffers(depth);
        if(target!=0)glDeleteTextures(target);
        fbo=depth=target=0;
    }

    void delete() {
        deleteProgram();
        deleteTarget();
        water=null;
        scenery.clear();
        logged=false;
    }
}
