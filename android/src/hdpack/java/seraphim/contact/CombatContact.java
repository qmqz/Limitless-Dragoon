package seraphim.contact;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.ArrayDeque;
import legend.core.gte.MV;
import legend.core.renderer.*;
import legend.game.combat.SEffe;
import legend.game.combat.effects.*;
import legend.game.modding.events.battle.BattleStartedEvent;
import legend.game.scripting.ScriptLifecycleEvent;
import org.apache.logging.log4j.LogManager;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector3i;

import static legend.core.GameEngine.*;
import static legend.game.combat.SEffe.transformWorldspaceToScreenspace;
import static legend.game.scripting.ScriptLifecycleEvent.Lifecycle.PRE_RENDER_CALLBACK;

/** Battle-only presentation changes. All script-visible effects keep their original type and ticker. */
@Mod(id="combat_contact",version="^3.0.0")
public final class CombatContact {
    private static final org.apache.logging.log4j.Logger LOG=LogManager.getLogger(CombatContact.class);
    private static final VarHandle PROJECTILE=field(ProjectileHitEffect14.class,"obj",Obj.class);
    private static final VarHandle SEGMENT=field(WeaponTrailEffect3c.class,"currentSegment_38",WeaponTrailEffectSegment2c.class);
    private static final VarHandle COUNT=field(WeaponTrailEffect3c.class,"segmentCount_0e",int.class);

    private static VarHandle field(Class<?> type,String name,Class<?> value) {
        try {
            return MethodHandles.privateLookupIn(type,MethodHandles.lookup()).findVarHandle(type,name,value);
        } catch(ReflectiveOperationException | RuntimeException ex) {
            LOG.warn("CombatContact retained stock renderer for "+type.getSimpleName(),ex);
            return null;
        }
    }

    public CombatContact(){ EVENTS.register(this); }

    @EventListener public void start(BattleStartedEvent event){ CombatShadows.attach(); }

    @EventListener public void render(ScriptLifecycleEvent e) {
        if(e.getLifecycle()!=PRE_RENDER_CALLBACK) return;
        var state=SCRIPTS.getState(e.scriptIndex);
        if(state==null || !(state.innerStruct_00 instanceof EffectManagerData6c<?> m) || m.effect_44==null ||
                state.renderer_08==null || !state.renderer_08.getClass().getName().startsWith(SEffe.class.getName()+"$$Lambda")) return;
        var type=m.effect_44.getClass();
        if(type==ProjectileHitEffect14.class && PROJECTILE!=null) {
            // The original simulator calls queueLine with this mesh. Reuse its depth,
            // rotations, seeded spread, bounces, frame counter, colours and destructor.
            if(PROJECTILE.get(m.effect_44)==null) PROJECTILE.set(m.effect_44,streak());
        } else if(type==GuardEffect06.class) {
            install(m,new Shield((GuardEffect06)m.effect_44));
        } else if(type==WeaponTrailEffect3c.class && SEGMENT!=null && COUNT!=null) {
            install(m,new Blade((WeaponTrailEffect3c)m.effect_44));
        }
    }

    private static <P extends EffectManagerParams<P>> void install(EffectManagerData6c<P> m,Pass pass) {
        var state=m.myScriptState_0e;
        var original=state.renderer_08;
        var effect=m.effect_44;
        state.setRenderer((s,manager)->{
            if(manager.effect_44!=effect || !pass.draw(manager.params_10)) original.accept(s,manager);
        });
    }

    private interface Pass {boolean draw(EffectManagerParams<?> p);}
    private static PolyBuilder buffer(String name) {
        return new PolyBuilder(name,VertexOrder.TRIANGLES).disableBackfaceCulling()
            .bufferUsage(BufferUsage.STREAMING).translucency(Translucency.B_PLUS_F);
    }
    private static void submit(PolyBuilder b,float z) {
        if(b.count()==0)return;
        var mesh=b.build();
        mesh.delete();
        MV tr=new MV();
        tr.transfer.set(GPU.getOffsetX(),GPU.getOffsetY(),z);
        RENDERER.queueOrthoModel(mesh,tr,QueuedModelStandard.class);
    }
    private static void point(PolyBuilder b,Vector2f v,Vector3i c,float energy) {
        b.addVertex(v.x,v.y,0).rgb(c.x*energy/255f,c.y*energy/255f,c.z*energy/255f);
    }
    private static void strip(PolyBuilder b,Vector2f[] a,Vector2f[] d,Vector3i rgb,float[] light,float start,float end) {
        for(int k=0;k<light.length-1;k++){
            point(b,a[k],rgb,start*light[k]); point(b,d[k],rgb,end*light[k]); point(b,a[k+1],rgb,start*light[k+1]);
            point(b,d[k],rgb,end*light[k]); point(b,d[k+1],rgb,end*light[k+1]); point(b,a[k+1],rgb,start*light[k+1]);
        }
    }

    private static Obj streak() {
        var b=new PolyBuilder("CombatContact - projectile").disableBackfaceCulling();
        // queueLine takes a unit Y axis. Stagger the head and feather across
        // the original half-pixel centre line, avoiding square end caps.
        float[] row={0,.26f,.64f,.86f,.94f,.985f,1};
        float[] weight={0,.2f,.68f,.96f,1,.52f,0};
        float[] width={.035f,.26f,.50f,.53f,.44f,.26f,.035f};
        float[] cross={-3,-1.5f,-.72f,0,.72f,1.5f,3};
        float[] luma={0,.14f,.69f,1,.69f,.14f,0};
        var rgb=new Vector3i(255);
        Vector2f[] prev=null;
        for(int r=0;r<row.length;r++){
            var next=new Vector2f[cross.length];
            for(int j=0;j<cross.length;j++)next[j]=new Vector2f(.5f+cross[j]*width[r],row[r]);
            if(prev!=null)strip(b,prev,next,rgb,luma,weight[r-1],weight[r]);
            prev=next;
        }
        return b.build();
    }

    private static final class Shield implements Pass {
        // GuardEffect06's five authored vertices, including its deliberate asymmetry.
        private static final int[] Y={-1000,-300,600,1000,-100}, Z={0,600,500,0,-500};
        private static final float[] DIST={-1.65f,-.78f,-.35f,0,.35f,.78f,1.65f};
        private static final float[] LIGHT={0,.11f,.56f,1,.56f,.11f,0};
        final GuardEffect06 effect;
        Shield(GuardEffect06 e){effect=e;}

        private static float project(EffectManagerParams<?> p,float x,float factor,Vector2f[] rim) {
            float z=0;
            var v=new Vector3f();
            for(int k=0;k<5;k++){
                v.set(x,Y[k]*p.scale_16.y*factor,Z[k]*p.scale_16.z*factor).add(p.trans_04);
                float viewZ=transformWorldspaceToScreenspace(v,rim[k]=new Vector2f());
                if(k==0)z=viewZ;
            }
            return z;
        }
        private static void face(PolyBuilder b,Vector2f c,Vector2f[] rim,Vector3i rgb,int white) {
            // Preserve white centre and hue at the rim. Grade down the last 3%
            // of the membrane to avoid the hard polygon step.
            float[] radius={0,.42f,.82f,.966f,1};
            float[] colour={0,.40f,.70f,.80f,0},shine={1,.50f,.13f,.045f,0};
            for(int k=0;k<5;k++){
                var a=rim[k]; var d=rim[(k+1)%5];
                for(int j=0;j<radius.length-1;j++){
                    for(int n=0;n<6;n++){
                        int r=j+(n==1||n==4||n==5?1:0);
                        var v=(n==2||n==3||n==5)?d:a;
                        float f=radius[r],u=colour[r]/255f,w=white*shine[r]/255f;
                        b.addVertex(c.x+(v.x-c.x)*f,c.y+(v.y-c.y)*f,0).rgb(w+u*rgb.x,w+u*rgb.y,w+u*rgb.z);
                    }
                }
            }
        }
        private static void ring(PolyBuilder b,Vector2f[] v,Vector3i rgb) {
            // Adjacent edges share the same miter so bends have neither open
            // cracks nor overlapping bright end caps at the expansion extremes.
            Vector2f[][] edge=new Vector2f[5][DIST.length];
            for(int k=0;k<5;k++){
                var u=new Vector2f(v[k]).sub(v[(k+4)%5]);
                var w=new Vector2f(v[(k+1)%5]).sub(v[k]);
                if(u.lengthSquared()<1e-6f||w.lengthSquared()<1e-6f)return;
                u.normalize();w.normalize();
                float scale=1f/Math.max(.40f,1+u.dot(w));
                var normal=new Vector2f(-u.y-w.y,u.x+w.x).mul(scale);
                for(int i=0;i<DIST.length;i++)edge[k][i]=new Vector2f(v[k]).fma(DIST[i],normal);
            }
            for(int k=0;k<5;k++)strip(b,edge[k],edge[(k+1)%5],rgb,LIGHT,1,1);
        }
        public boolean draw(EffectManagerParams<?> p) {
            effect._02++;
            effect._04+=0x400;
            Vector2f c=new Vector2f();
            float z=transformWorldspaceToScreenspace(p.trans_04,c)/4;
            if(z+p.z_22<0xa0)return true;
            float offset=Math.min((float)p.z_22,0xffe-z);
            var rim=new Vector2f[5];
            project(p,p.scale_16.x*1024,1,rim);
            var rgb=new Vector3i(p.colour_1c);
            int total=Math.clamp(rgb.x-1,0,128)+Math.clamp(rgb.y-1,0,128)+Math.clamp(rgb.z-1,0,128);
            var b=buffer("CombatContact - guard");
            face(b,c,rim,rgb,Math.min(255,total*2/3*2));
            submit(b,(z+offset)*4);
            var delta=new Vector3i(rgb.x>>>2,rgb.y>>>2,rgb.z>>>2);
            int x=0,s=4096;
            for(int i=0;i<4;i++) {
                x=(int)(x+p.scale_16.x*1024);
                s+=effect._04/4;
                rgb.sub(delta);
                float depth=project(p,x,s/4096f,rim);
                b=buffer("CombatContact - guard rim");
                ring(b,rim,rgb);
                submit(b,depth+offset*4);
            }
            return true;
        }
    }

    private static final class Blade implements Pass {
        private record Pose(Vector3f grip,Vector3f direction,float length) {}
        private final ArrayDeque<Pose> history=new ArrayDeque<>();
        private final WeaponTrailEffect3c effect;
        private WeaponTrailEffectSegment2c last;
        private static final float[] ACROSS={0,.26f,.58f,.83f,.94f,.982f,1};
        private static final float[] LIGHT={0,.12f,.46f,.75f,.93f,1,0};
        Blade(WeaponTrailEffect3c trail){effect=trail;}

        private static Pose pose(WeaponTrailEffectSegment2c segment) {
            var tip=segment.endpointCoords_04[1];
            // The game's ticker moves the inner endpoint 25% towards the tip.
            // Recover the sampled grip for the swept rotation, then apply the
            // same width decay to each section of the trail.
            var grip=new Vector3f(segment.endpointCoords_04[0]).lerp(tip,-1f/3);
            var d=new Vector3f(tip).sub(grip);
            float length=d.length();
            if(length<1e-5f || !Float.isFinite(length))return null;
            return new Pose(grip,d.div(length),length);
        }

        // A winding blade sweeps back across its own projection. End the fan
        // at the turn or a held pose, so the two additive fans don't stack.
        private int sweepEnd(float life) {
            Vector2f tip=null,move=null;
            int age=0;
            for(Pose pose:history) {
                var next=new Vector2f();
                transformWorldspaceToScreenspace(new Vector3f(pose.grip).fma(pose.length,pose.direction),next);
                if(tip!=null) {
                    var step=new Vector2f(next).sub(tip);
                    if(move!=null && move.lengthSquared()>36 &&
                        (step.dot(move)<0 || step.lengthSquared()<.015f*move.lengthSquared()))break;
                    move=step;
                    if(++age>=life)break;
                }
                tip=next;
            }
            return age;
        }

        public boolean draw(EffectManagerParams<?> p) {
            int count=(int)COUNT.get(effect);
            var head=(WeaponTrailEffectSegment2c)SEGMENT.get(effect);
            if(head==null || count<=0 || count>64)return false;
            Pose sample=pose(head);
            if(sample==null)return false;
            if(head!=last){
                last=head;
                history.addFirst(sample);
                while(history.size()>17)history.removeLast();
            }
            if(history.size()<2)return false;
            var tmp=new Vector2f();
            float z=transformWorldspaceToScreenspace(head.endpointCoords_04[1],tmp)/4+p.z_22;
            if(z<0xa0)return true;
            // setWeaponTrailSegmentCount stores four subdivisions per script sample.
            float life=count/4f;
            int end=sweepEnd(life);
            var b=buffer("CombatContact - blade");
            Pose old=null;
            // strip copies coordinates into the builder, so only two rows need to stay live.
            var prev=new Vector2f[ACROSS.length];
            var edge=new Vector2f[ACROSS.length];
            for(int j=0;j<ACROSS.length;j++){
                prev[j]=new Vector2f();
                edge[j]=new Vector2f();
            }
            var base=new Vector3f();
            var dir=new Vector3f();
            var inner=new Vector3f();
            var a=new Vector2f();
            var d=new Vector2f();
            float prevGain=0;
            int age=0;
            for(Pose next:history) {
                if(old==null){old=next;continue;}
                if(age>=end)break;
                float dot=Math.clamp(old.direction.dot(next.direction),-1,1);
                double angle=Math.acos(dot),sine=Math.sin(angle);
                if(dot<-.997f)return false; // ambiguous half turn
                int steps=Math.max(3,(int)Math.ceil(angle/.083));
                for(int k=age==0?0:1;k<=steps;k++){
                    float f=(float)k/steps,at=age+f;
                    base.set(old.grip).lerp(next.grip,f);
                    dir.set(old.direction);
                    if(sine>1e-5)dir.mul((float)(Math.sin(angle*(1-f))/sine)).fma((float)(Math.sin(angle*f)/sine),next.direction);
                    else dir.lerp(next.direction,f);
                    dir.mul(old.length+(next.length-old.length)*f);
                    transformWorldspaceToScreenspace(inner.set(base).fma(1-(float)Math.pow(.75,at+1),dir),a);
                    transformWorldspaceToScreenspace(base.add(dir),d);
                    if(!a.isFinite()||!d.isFinite()||Math.max(Math.abs(a.x),Math.abs(a.y))>5000 ||
                       Math.max(Math.abs(d.x),Math.abs(d.y))>5000)return false;
                    for(int j=0;j<edge.length;j++)edge[j].set(a).lerp(d,ACROSS[j]);
                    float fade=Math.clamp((end-at)*1.85f,0,1);
                    float gain=Math.max(0,1-at/life)*fade*fade*(3-2*fade);
                    if(age!=0 || k!=0)strip(b,prev,edge,p.colour_1c,LIGHT,prevGain,gain);
                    var swap=prev;prev=edge;edge=swap;
                    prevGain=gain;
                }
                old=next;
                age++;
            }
            submit(b,Math.min(z,0xffe)*4);
            return true;
        }
    }
}
