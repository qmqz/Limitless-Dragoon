package seraphim.transitions;

import seraphim.pixel.Art.Access;
import legend.core.gpu.Bpp;
import legend.core.gpu.Gpu;
import legend.core.gpu.GpuCommand;
import legend.core.renderer.BufferUsage;
import legend.core.renderer.Obj;
import legend.core.renderer.PolyBuilder;
import legend.core.renderer.QuadBuilder;
import legend.core.renderer.QueuedModel;
import legend.core.renderer.QueuedModelStandard;
import legend.core.renderer.RenderBatch;
import legend.core.renderer.RenderEngine;
import legend.core.renderer.SubmapWidescreenMode;
import legend.game.EngineState;
import legend.game.combat.effects.EffectManagerData6c;
import legend.game.combat.effects.ScreenCaptureEffect1c;
import legend.game.modding.coremod.CoreMod;
import legend.game.modding.events.RenderEvent;
import legend.game.scripting.ScriptLifecycleEvent;
import legend.game.title.Ttle;
import org.apache.logging.log4j.LogManager;
import org.joml.Matrix4f;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;

import static legend.core.GameEngine.*;
import static legend.game.EngineStates.currentEngineState_8004dd04;
import static legend.game.FullScreenEffects.fullScreenEffect_800bb140;
import static legend.game.Graphics.orderingTableSize_1f8003c8;
import static legend.game.Scus94491BpeSegment.rcos;
import static legend.game.Scus94491BpeSegment.rsin;

/** Boxagon fades and viewport alignment for title and combat frame copies. */
@Mod(id="transition_fx", version="^3.0.0")
public final class Transitions extends GpuCommand {
    private final Matrix4f projection=new Matrix4f();

    private final Capture capture;

    public Transitions() {
        Capture hook=null;
        try {
            hook=new Capture();
        } catch(ReflectiveOperationException ex) {
            LogManager.getLogger(Transitions.class).warn("Keeping original battle and title captures on this build",ex);
        }
        capture=hook;
        EVENTS.register(this);
    }

    @EventListener
    public void onRender(ScriptLifecycleEvent event) {
        if(capture==null || event.getLifecycle()!=ScriptLifecycleEvent.Lifecycle.POST_RENDER_CALLBACK)return;
        var state=SCRIPTS.getState(event.scriptIndex);
        if(state==null || !(state.innerStruct_00 instanceof EffectManagerData6c<?> manager) ||
           !(manager.effect_44 instanceof ScreenCaptureEffect1c fx) ||
           fx.getClass()!=ScreenCaptureEffect1c.class)return;
        if(RENDERER.getRenderMode()!=EngineState.RenderMode.PERSPECTIVE ||
           CONFIG.getConfig(CoreMod.ALLOW_WIDESCREEN_CONFIG.get()) ||
           RENDERER.getNativeWidth()!=320 || RENDERER.getNativeHeight()!=240 ||
           RENDERER.getRenderWidth()*3==RENDERER.getRenderHeight()*4)return;
        capture.apply(fx);
    }

    private static final class Capture {
        private final Access batch, object, original, transform;
        private Capture() throws ReflectiveOperationException {
            batch=new Access(RenderEngine.class,"mainBatch",RenderBatch.class);
            object=new Access(QueuedModel.class,"obj",Obj.class);
            transform=new Access(QueuedModel.class,"transforms",Matrix4f.class);
            original=new Access(ScreenCaptureEffect1c.class,"screenshot",Obj.class);
        }
        private void alignTitle() {
            // The expanded field projection rounds its width to an even number.
            // Feeding the unrounded span back into itself in Ttle.renderLogoFlash
            // pulls the dark border inward a few pixels on every successive draw.
            if(CONFIG.getConfig(CoreMod.LEGACY_WIDESCREEN_MODE_CONFIG.get())!=SubmapWidescreenMode.EXPANDED ||
               RENDERER.getRenderMode()!=EngineState.RenderMode.LEGACY || RENDERER.getNativeHeight()!=240)return;
            float actual=RENDERER.getNativeWidth()+2f*RENDERER.getWidescreenOrthoOffsetX();
            var queue=((RenderBatch)batch.get(RENDERER)).orthoPool;
            for(int i=queue.size()-1;i>=0;i--) {
                var draw=queue.get(i);
                if(object.get(draw)!=RENDERER.renderBufferQuad)continue;
                var matrix=(Matrix4f)transform.get(draw);
                if(matrix.m32()==30f && matrix.m30()==0f && matrix.m31()==0f &&
                   matrix.m11()==240f && Math.abs(matrix.m00()-actual)<2f)matrix.m00(actual);
            }
        }
        private void apply(ScreenCaptureEffect1c fx) {
            var models=((RenderBatch)batch.get(RENDERER)).modelPool;
            if(models.isEmpty())return;
            var submitted=models.get(models.size()-1);
            if(object.get(submitted)!=original.get(fx))return;

            // With widescreen disabled RenderBatch projects 320 units across the
            // entire texture. The source crop must use that same 320-unit span.
            // Only replace this draw's UV mesh. Keep the actual frame copy, lifetime,
            // perspective transform, depth, clipping, light and tint from the game.
            float w=fx.captureW_04/320f,h=fx.captureH_08/240f;
            float left=.5f-w*.5f,top=-.5f+h*.5f;
            Obj mesh;
            if(fx.rendererIndex_0c==0){
                mesh=new PolyBuilder("Imago capture").bpp(Bpp.BITS_24).disableBackfaceCulling()
                    .addVertex(-.5f,.5f,0).uv(left,top-h)
                    .addVertex(0,-.5f,0).uv(.5f,top)
                    .addVertex(.5f,.5f,0).uv(left+w,top-h).build();
            }else if(fx.rendererIndex_0c==1){
                mesh=new QuadBuilder("Battle capture").bpp(Bpp.BITS_24).disableBackfaceCulling()
                    .pos(-.5f,-.5f,0).posSize(1,1).uv(left,top).uvSize(w,-h).build();
            }else return;
            object.set(submitted,mesh);
            mesh.delete();
        }
    }

    @EventListener
    public void onFrame(RenderEvent event) {
        if(capture!=null && currentEngineState_8004dd04 instanceof Ttle)capture.alignTitle();
        // Scripts can change the fade after RenderEvent. At GPU.endFrame, the engine
        // has computed the exact colour, including held black and the zero endpoint.
        if(RenderEngine.legacyMode==0 && orderingTableSize_1f8003c8>30)
            GPU.queueCommand(0,this);
    }

    @Override public void render(Gpu gpu) {
        var fade=fullScreenEffect_800bb140;
        int type=fade.type_00, level=fade.currentColour_28;
        if((type!=5 && type!=6) || level<=0 || RenderEngine.legacyMode!=0)return;

        // Same cell order, integer PSX angle, two fixed corners, two moving corners
        // and grey ramp as FullScreenEffects.drawBoxagonEffect. No extra clock.
        var tiles=new PolyBuilder("Boxagon fade").bufferUsage(BufferUsage.STREAMING)
            .disableBackfaceCulling();
        for(int x=0;x<8;x++)for(int y=0;y<6;y++){
            int angle=level-11*(type==5?12-x-y:x+y);
            if(angle<=0)continue;
            int theta=Math.min(angle,123)*1024/123;
            int inset=angle>=123?0:20-rsin(theta)*20/4096;
            float shade=angle>=123?0f:(rcos(theta)/17)/255f;
            int l=x*40,t=y*40,r=l+40,b=t+40;
            tiles.addVertex(l+inset,t+inset,0).monochrome(shade);
            tiles.addVertex(r,t,0);
            tiles.addVertex(l,b,0);
            tiles.addVertex(l,b,0);
            tiles.addVertex(r,t,0);
            tiles.addVertex(r-inset,b-inset,0);
        }
        // Match the active orthographic projection, including the field's wider
        // pixel aspect ratio. The matrix overload takes absolute viewport coords.
        float width=RENDERER.getNativeWidth(), extra=2f*RENDERER.getWidescreenOrthoOffsetX();
        width+=RENDERER.getRenderMode()==EngineState.RenderMode.PERSPECTIVE?extra*width/320f:extra;
        projection.scaling(width/320f,RENDERER.getNativeHeight()/240f,1f).m32(120f);
        var mesh=tiles.build();
        mesh.delete(); // Deferred until the draw queue has drained.
        RENDERER.queueOrthoModel(mesh,projection,QueuedModelStandard.class).worldScissor()
            .set(0,0,RENDERER.getRenderWidth(),RENDERER.getRenderHeight());
    }
}
