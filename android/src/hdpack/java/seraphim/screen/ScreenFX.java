package seraphim.screen;

import seraphim.pixel.Art.Access;
import java.util.function.Consumer;
import legend.core.MathHelper;
import legend.core.gpu.Bpp;
import legend.core.gpu.Gpu;
import legend.core.gpu.GpuCommand;
import legend.game.combat.Battle;
import legend.game.combat.SBtld;
import legend.game.modding.events.RenderEvent;
import org.joml.Vector2f;
import static legend.game.EngineStates.currentEngineState_8004dd04;
import legend.core.renderer.*;
import legend.game.EngineState;
import legend.game.combat.effects.EffectManagerData6c;
import legend.game.combat.effects.EffectManagerParams.VoidType;
import legend.game.combat.effects.RainEffect08;
import legend.game.combat.effects.ScreenDistortionEffectData08;
import legend.game.modding.coremod.CoreMod;
import legend.game.scripting.ScriptLifecycleEvent;
import legend.game.scripting.ScriptState;
import org.apache.logging.log4j.LogManager;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;
import static legend.core.GameEngine.*;
import static legend.game.Graphics.displayHeight_1f8003e4;
import static legend.game.Graphics.displayWidth_1f8003e0;
import static legend.game.scripting.ScriptLifecycleEvent.Lifecycle.*;

/** Renderer-only hooks. Allocations, attachments, animation and teardown stay with the game. */
@Mod(id="screen_fx", version="^3.0.0")
public final class ScreenFX {
    private final Access waveDispatch, waveType;
    private final Dissolve dissolve;
    private final Consumer<ScriptState<EffectManagerData6c<VoidType>>> continuousWave = this::drawWave;
    private final float[] u = new float[241], v = new float[241];

    public ScreenFX() {
        Access renderers=null, type=null;
        try {
            var cls=ScreenDistortionEffectData08.class;
            type=new Access(cls,"type",int.class);
            renderers=new Access(cls,"screenDistortionEffectRenderers_80119fd4",Consumer[].class);
        } catch (ReflectiveOperationException ex) {
            LogManager.getLogger(ScreenFX.class).warn("ScreenFX keeping stock distortion on this game version",ex);
        }
        waveDispatch=renderers;
        waveType=type;
        Dissolve entry=null;
        try {
            entry=new Dissolve();
        } catch (ReflectiveOperationException ex) {
            LogManager.getLogger(ScreenFX.class).warn("ScreenFX keeping stock battle entry on this game version",ex);
        }
        dissolve=entry;
        EVENTS.register(this);
    }

    @EventListener
    @SuppressWarnings("unchecked")
    public void onScript(ScriptLifecycleEvent event) {
        var lifecycle=event.getLifecycle();
        if(lifecycle!=PRE_TICK_CALLBACK && lifecycle!=PRE_RENDER_CALLBACK)return;
        var state=SCRIPTS.getState(event.scriptIndex);
        if(state==null || !(state.innerStruct_00 instanceof EffectManagerData6c<?> m))return;

        // The rain renderer owns this template and submits it for each unchanged endpoint pair.
        if(lifecycle==PRE_RENDER_CALLBACK){
            if(m.effect_44 instanceof RainEffect08 rain && rain.obj==null &&
               (m.params_10.flags_00 & 0x30000000)==0x10000000) rain.obj=drop();
            return;
        }
        // This effect draws in tick() and advances its angle in render(). Keep blur and
        // both ticker slots intact. Only this instance's active wave slot is set.
        if(waveDispatch!=null && m.effect_44 instanceof ScreenDistortionEffectData08 wave &&
           wave.getClass()==ScreenDistortionEffectData08.class && displayHeight_1f8003e4==240 &&
           displayWidth_1f8003e0==320) {
            int type=(int)waveType.get(wave);
            if(type!=0 && type!=1)return;
            var table=(Consumer<ScriptState<EffectManagerData6c<VoidType>>>[])waveDispatch.get(wave);
            if(table.length==3 && table[type]!=continuousWave)table[type]=continuousWave;
        }
    }

    private static Obj drop() {
        // The unmodified line is a 1 by 1 quad in the line's own coordinate system.
        // Keep its centre at x=.5 and both endpoints at y=0/1. Taper the trailing
        // exposure, round the leading tip and grade the additive edges down to zero.
        float[] y={0f,.33f,.78f,.94f,.985f,1f};
        float[] width={.34f,.75f,.98f,1f,.78f,.21f};
        float[] light={0f,.30f,.79f,1f,.90f,.05f};
        float[] x={-.96f,-.12f,0f,.12f,.96f};
        float[] strength={0f,.91f,1f,.91f,0f};
        var p=new PolyBuilder("Rain exposure",VertexOrder.TRIANGLE_STRIP);
        for(int k=0;k<x.length-1;k++) {
            // Duplicate the two end vertices between strips (zero-area connector).
            if(k!=0) {
                int last=y.length-1;
                p.addVertex(.5f+x[k]*width[last],1f,0f);
                p.addVertex(.5f+x[k]*width[0],0f,0f).monochrome(0f);
            }
            for(int j=0;j<y.length;j++) {
                for(int i=k;i<=k+1;i++)
                    p.addVertex(.5f+x[i]*width[j],y[j],0f).monochrome(strength[i]*light[j]);
            }
        }
        return p.build();
    }

    // Match the game's integer scanline grouping and advance once per source row.
    // Within a group, interpolate a single row of the last frame across all destination
    // rows. At a shared boundary both strips now sample the exact same UV.
    private int half(int sign, int limit, float base, int amplitude, int stretch) {
        int distance=0, source=0;
        float angle=base;
        while(distance<limit && distance<120) {
            float group=(MathHelper.sin(angle)+1f)*stretch+1f;
            int count=Math.max(1,(int)group);
            for(int j=1;j<=count && distance+j<=120;j++) {
                int d=distance+j, i=120+sign*d;
                float phase=base+sign*(d-.5f)*.05f;
                u[i]=(GPU.getOffsetX()-160f-MathHelper.sin(phase)*amplitude)/320f;
                v[i]=.5f-sign*(source+j/(float)count)/240f;
            }
            distance+=count;
            source++;
            angle+=group*.05f;
        }
        return Math.min(distance,120);
    }

    private void drawWave(ScriptState<EffectManagerData6c<VoidType>> state) {
        var m=state.innerStruct_00;
        var wave=(ScreenDistortionEffectData08)m.effect_44;
        var s=m.params_10.scale_16;
        int amplitude=(int)(s.x*4096)>>8;
        int stretch=(int)(s.y*4096)>>11;
        int rows=(int)(s.z*4096)*15>>9;
        if(rows<=0)return;
        u[120]=(GPU.getOffsetX()-160f-MathHelper.sin(wave.angle_00)*amplitude)/320f;
        v[120]=.5f;
        int top=120-half(-1,rows-1,wave.angle_00,amplitude,stretch);
        int bottom=120+half(1,rows,wave.angle_00,amplitude,stretch);
        var col=m.params_10.colour_1c;
        var p=new PolyBuilder("Continuous screen wave",VertexOrder.TRIANGLE_STRIP)
            .disableBackfaceCulling().bufferUsage(BufferUsage.STREAMING)
            .bpp(Bpp.BITS_24).translucency(Translucency.of(m.params_10.flags_00>>>28&3));

        // A repeating frame texture otherwise picks up a moving strip from the opposite
        // side. Ease displacement to zero near each border without changing sampler state.
        float edge=Math.min(.49f,(1.8f*Math.abs(amplitude)+Math.abs(GPU.getOffsetX()-160)+1f)/320f);
        float[] columns={0f,edge,1f-edge,1f};
        for(int k=0;k<3;k++) {
            if(k!=0) {
                p.addVertex(columns[k],GPU.getOffsetY()+bottom-120,0);
                p.addVertex(columns[k],GPU.getOffsetY()+top-120,0);
            }
            for(int i=top;i<=bottom;i++){
                float shift=Math.clamp(u[i],-.98f*edge,.98f*edge);
                for(int c=k;c<=k+1;c++) {
                    float x=columns[c];
                    p.addVertex(x,GPU.getOffsetY()+i-120,0).uv(x+(c==0||c==3?0f:shift),v[i]);
                    if(p.count()==1)p.rgb(col.x/128f,col.y/128f,col.z/128f);
                }
            }
        }
        boolean wide=RENDERER.getRenderMode()==EngineState.RenderMode.PERSPECTIVE &&
            CONFIG.getConfig(CoreMod.ALLOW_WIDESCREEN_CONFIG.get());
        float fullWidth=wide ? Math.max(displayWidth_1f8003e0,
            RENDERER.window().getWidth()/(float)RENDERER.window().getHeight()*displayHeight_1f8003e4) :
            displayWidth_1f8003e0;
        wave.transforms.scaling(fullWidth,1f,1f);
        wave.transforms.transfer.set((displayWidth_1f8003e0-fullWidth)*.5f,0,119);
        var obj=p.build();
        obj.delete(); // Engine defers deletion through the draw queue.
        RENDERER.queueOrthoModel(obj,wave.transforms,QueuedModelStandard.class)
            .texture(RENDERER.getLastFrame());
    }

    @EventListener
    public void onFrame(RenderEvent event) {
        if(dissolve!=null && currentEngineState_8004dd04 instanceof Battle &&
           (int)dissolve.active.get()!=-1 && RENDERER.getWidescreenOrthoOffsetX()>0f) {
            // SBtld queues the tiles after RenderEvent. GPU.endFrame runs this command
            // once they are queued, before the renderer submits the orthographic batch.
            GPU.queueCommand(0,dissolve);
        }
    }

    private static final class Dissolve extends GpuCommand {
        private final Access active, square, baseWidth, mainBatch, object, uv;
        private Dissolve() throws ReflectiveOperationException {
            active=new Access(SBtld.class,"_8004f6e4",int.class);
            square=new Access(SBtld.class,"dissolveSquare",Obj.class);
            baseWidth=new Access(SBtld.class,"dissolveDisplayWidth",float.class);
            mainBatch=new Access(RenderEngine.class,"mainBatch",RenderBatch.class);
            object=new Access(QueuedModel.class,"obj",Obj.class);
            uv=new Access(QueuedModel.class,"uvOffset",Vector2f.class);
        }

        @Override public void render(Gpu gpu) {
            var tile=(Obj)square.get();
            if(tile==null || RENDERER.getNativeHeight()!=240 ||
               RENDERER.getRenderMode()!=EngineState.RenderMode.PERSPECTIVE)return;
            float base=(float)baseWidth.get();
            if(base!=RENDERER.getNativeWidth())return;
            var previous=RENDERER.getLastFrame();
            float w=previous.width*240f/previous.height;
            if(Math.abs((w-320f)*.5f-RENDERER.getWidescreenOrthoOffsetX())>.1f)return;
            // Match SBtld's actual column span. Dividing U by the native width
            // makes the right-hand columns wrap to the left side of the frame.
            float span=w*(base/320f);
            if(span<=base+.01f)return;
            var queue=((RenderBatch)mainBatch.get(RENDERER)).orthoPool;
            Obj adjusted=null;
            for(int i=0;i<queue.size();i++) {
                var item=queue.get(i);
                if(object.get(item)!=tile)continue;
                if(adjusted==null) {
                    adjusted=new QuadBuilder("Battle dissolve tile")
                        .bpp(Bpp.BITS_24).translucency(Translucency.HALF_B_PLUS_HALF_F)
                        .size(8f,8f).uv(0f,8f/240f).uvSize(7f/span,-8f/240f).build();
                    adjusted.delete();
                }
                var offset=(Vector2f)uv.get(item);
                offset.x=Math.min(offset.x*base,span-7f)/span;
                object.set(item,adjusted);
            }
        }
    }
}
