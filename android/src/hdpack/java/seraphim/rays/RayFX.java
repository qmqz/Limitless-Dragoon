package seraphim.rays;

import legend.core.QueuePool;
import legend.core.renderer.*;
import legend.game.combat.Battle;
import legend.game.combat.effects.*;
import legend.game.scripting.ScriptLifecycleEvent;
import org.apache.logging.log4j.LogManager;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;
import org.lwjgl.system.MemoryUtil;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.HashMap;
import java.util.Map;

import static legend.core.GameEngine.*;
import static legend.game.EngineStates.currentEngineState_8004dd04;
import static legend.game.scripting.ScriptLifecycleEvent.Lifecycle.*;
import static legend.game.tmd.TmdObjLoader.VERTEX_SIZE;

/** Refine only the draws emitted inside the named effect's own render callback.
 * Keep the engine's animation, occlusion, projection, colour and draw order. */
@Mod(id="ray_fx",version="^3.0.0")
public final class RayFX {
    private static final org.apache.logging.log4j.Logger LOG=LogManager.getLogger(RayFX.class);
    private static final int V=VERTEX_SIZE;
    private final Map<Integer,Scope> scopes=new HashMap<>();
    private VarHandle batch,object,first,count;

    private static VarHandle handle(Class<?> cls,String name,Class<?> type) throws ReflectiveOperationException {
        return MethodHandles.privateLookupIn(cls,MethodHandles.lookup()).findVarHandle(cls,name,type);
    }

    public RayFX(){
        try{
            batch=handle(RenderEngine.class,"mainBatch",RenderBatch.class);
            object=handle(QueuedModel.class,"obj",Obj.class);
            first=handle(QueuedModel.class,"startVertex",int.class);
            count=handle(QueuedModel.class,"vertexCount",int.class);
            if(V==16) EVENTS.register(this);
        }catch(ReflectiveOperationException | RuntimeException e){
            LOG.warn("RayFX disabled on this renderer",e);
        }
    }

    private static final class Scope {
        Object effect;
        int start=-1;
        boolean failed;
        final Map<Region,Texture> textures=new HashMap<>();
        void clear(){
            for(Texture t:textures.values())t.delete();
            textures.clear();
        }
    }
    @EventListener public void script(ScriptLifecycleEvent e){
        var phase=e.getLifecycle();
        if(phase==PRE_DEALLOCATE){
            Scope scope=scopes.remove(e.scriptIndex);
            if(scope!=null)scope.clear();
            return;
        }
        if((phase!=PRE_RENDER_CALLBACK && phase!=POST_RENDER_CALLBACK) ||
           !(currentEngineState_8004dd04 instanceof Battle))return;
        var state=SCRIPTS.getState(e.scriptIndex);
        if(state==null || !(state.innerStruct_00 instanceof EffectManagerData6c<?> m))return;
        var fx=m.effect_44;
        if(!(fx instanceof RadialGradientEffect14 || fx instanceof GradientRaysEffect24 ||
             fx instanceof MoonlightStarsEffect18 || fx instanceof StarChildrenMeteorEffect10 ||
             fx instanceof LensFlareEffect50 || fx instanceof StarChildrenImpactEffect20))return;
        Scope ctx=scopes.computeIfAbsent(e.scriptIndex,k->new Scope());
        if(ctx.effect!=fx){
            ctx.clear();ctx.effect=fx;ctx.failed=false;ctx.start=-1;
        }
        if(ctx.failed)return;
        var main=(RenderBatch)batch.get(RENDERER);
        var q=fx instanceof StarChildrenImpactEffect20?main.modelPool:main.orthoPool;
        if(phase==PRE_RENDER_CALLBACK){
            ctx.start=q.size();
            return;
        }
        int start=ctx.start;
        ctx.start=-1;
        if(start<0 || q.size()<=start)return;
        try{
            if(fx instanceof RadialGradientEffect14)radial(q,start);
            else if(fx instanceof GradientRaysEffect24 rays)rays(q,start,rays.type_1c);
            else if(fx instanceof StarChildrenImpactEffect20)impacts(q,start,ctx);
            else if((m.params_10.flags_00&0x7000_0000)==0x5000_0000)sprites(q,start,ctx);
        }catch(RuntimeException problem){
            ctx.failed=true;
            LOG.warn("RayFX kept the stock renderer for "+fx.getClass().getSimpleName(),problem);
        }
    }

    private MeshObj meshObj(QueuedModel<?,?> item){
        return object.get(item) instanceof MeshObj o?o:null;
    }

    private static void point(PolyBuilder b,float x,float y,float[] v,int i,float amount){
        b.addVertex(x,y,0).rgb(v[i+11]*amount,v[i+12]*amount,v[i+13]*amount);
    }
    private void bindSlices(QueuePool<QueuedModel<?,?>> q,int start,PolyBuilder b,int per){
        var obj=b.build();
        obj.delete();
        for(int i=start;i<q.size();i++){
            object.set(q.get(i),obj);
            q.get(i).vertices((i-start)*per,per);
        }
    }

    // Closed cubic interpolation through every original projected anchor on both rims.
    // Keep deliberately low-sided polygons. Leave the native gradient stops untouched.
    private static float curve(float[][] v,int k,int offset,float t){
        int n=v.length;
        float a=v[(k+n-1)%n][offset],b=v[k][offset],c=v[(k+1)%n][offset],d=v[(k+2)%n][offset];
        if(t==1f)return c;
        return b+.5f*t*(c-a+t*(2*a-5*b+4*c-d+t*(3*(b-c)+d-a)));
    }
    private static void edge(PolyBuilder b,float[][] v,int k,int offset,float t){
        point(b,curve(v,k,offset,t),curve(v,k,offset+1,t),v[k],offset,1);
    }
    private void radial(QueuePool<QueuedModel<?,?>> q,int start){
        int n=q.size()-start;
        if(n!=16 && n!=32 && n!=64)return;
        var v=new float[n][];
        boolean ring=false;
        Translucency mode=null;
        for(int k=0;k<n;k++){
            var obj=meshObj(q.get(start+k));
            if(obj==null || obj.meshes.length!=1)return;
            if(k==0){ring=obj.name.equals("Ring gradient quad");mode=obj.meshes[0].translucencyMode();}
            if(!obj.name.equals(ring?"Ring gradient quad":"Ring gradient triangle"))return;
            v[k]=obj.meshes[0].vertices();
            if(v[k].length!=(ring?4:3)*V || obj.meshes[0].translucencyMode()!=mode)return;
        }
        if(mode==null)return;
        for(int k=0;k<n;k++){
            // A clipped projection is not a regular ellipse. Avoid smoothing across its break.
            for(int a=ring?0:V;a<v[k].length;a+=2*V)
                if(Math.abs(v[k][a])>=1023 || Math.abs(v[k][a+1])>=1023)return;
        }
        int steps=128/n;
        var b=new PolyBuilder("RayFX radial").bufferUsage(BufferUsage.STREAMING).translucency(mode);
        for(int k=0;k<n;k++){
            float[] p=v[k];
            for(int j=0;j<steps;j++){
                float t0=(float)j/steps,t1=(float)(j+1)/steps;
                if(ring){
                    edge(b,v,k,0,t0);edge(b,v,k,0,t1);edge(b,v,k,2*V,t0);
                    edge(b,v,k,2*V,t0);edge(b,v,k,0,t1);edge(b,v,k,2*V,t1);
                }else{
                    point(b,p[0],p[1],p,0,1);
                    edge(b,v,k,V,t0);edge(b,v,k,V,t1);
                }
            }
        }
        bindSlices(q,start,b,steps*(ring?6:3));
    }

    // The stock red beam peaks on its second side. Preserve this bias and the
    // area under the light profile while feathering the two angular edges.
    private static final float[][] PROFILE={
        {},{0,.12f,.42f,.90f,1.07f,.49f,0},{0,.14f,.60f,1.20f,.60f,.14f,0}
    };
    private static void mid(PolyBuilder b,float[] v,int type,int j){
        float t=j/6f;
        point(b,v[V]+(v[2*V]-v[V])*t,v[V+1]+(v[2*V+1]-v[V+1])*t,v,3*V,PROFILE[type][j]);
    }
    private void rays(QueuePool<QueuedModel<?,?>> q,int start,int type){
        if(type!=1 && type!=2)return;
        var b=new PolyBuilder("RayFX beams").bufferUsage(BufferUsage.STREAMING).translucency(Translucency.B_PLUS_F);
        for(int i=start;i<q.size();i++){
            var obj=meshObj(q.get(i));
            if(obj==null || !obj.name.equals("GradientRay") || obj.meshes.length!=1)return;
            var v=obj.meshes[0].vertices();
            if(v.length!=4*V)return;
            for(int j=0;j<6;j++){
                point(b,v[0],v[1],v,0,1);mid(b,v,type,j);mid(b,v,type,j+1);
                mid(b,v,type,j+1);mid(b,v,type,j);point(b,v[3*V],v[3*V+1],v,3*V,1);
            }
        }
        bindSlices(q,start,b,36);
    }
    // Decode a single 4-bit tile after the game has uploaded its TIM and selected
    // the CLUT. Never sample across atlas neighbours, including mirrored quarters.
    private record Region(int x,int y,int w,int h,int palette,boolean flare) {
        static Region sprite(SpriteMetrics08 m){
            return new Region(m.u_00,m.v_02,m.w_04,m.h_05,m.clut_06&65535,false);
        }
        Texture read(){return read(null);}
        Texture read(Texture existing){
            if(w<=0 || h<=0 || w>256 || h>256 || x<0 || y<0 || x+(w+3)/4>1024 || y+h>512)return null;
            int[] pal=new int[16];
            for(int i=0;i<16;i++)pal[i]=GPU.getPixel15((palette&63)*16+i,(palette>>6)&511);
            float[] rgb=new float[w*h*3];
            int any=0;
            for(int v=0;v<h;v++)for(int u=0;u<w;u++){
                int px=pal[GPU.getPixel15(x+(u>>2),y+v)>>(4*(u&3))&15];
                // Mixed opaque/translucent palettes require the stock two-pass shader.
                if(px!=0 && (px&32768)==0)return null;
                any|=px&32767;
                for(int k=0;k<3;k++)rgb[3*(v*w+u)+k]=(px>>(5*k)&31)*255f/31f;
            }
            if(any==0)return null;
            float[] tmp=rgb.clone();
            // Soften quantisation on smooth concentric ghosts. Stars and
            // meteors retain their original single-texel glints.
            int passes=flare?3:1;
            float a=flare?.24f:.075f;
            for(int pass=0;pass<passes;pass++){
                for(int v=0;v<h;v++)for(int u=0;u<w;u++)for(int k=0;k<3;k++){
                    int i=3*(v*w+u)+k;
                    tmp[i]=rgb[i]+a*(rgb[u==0?i:i-3]+rgb[u+1==w?i:i+3]-2*rgb[i]);
                }
                for(int v=0;v<h;v++)for(int u=0;u<w;u++)for(int k=0;k<3;k++){
                    int i=3*(v*w+u)+k;
                    rgb[i]=tmp[i]+a*(tmp[v==0?i:i-3*w]+tmp[v+1==h?i:i+3*w]-2*tmp[i]);
                }
            }
            var data=MemoryUtil.memAlloc(w*h*4);
            try{
                for(int i=0;i<rgb.length;i+=3){
                    for(int k=0;k<3;k++)data.put((byte)Math.round(rgb[i+k]));
                    data.put((byte)255);
                }
                data.flip();
                if(existing!=null){
                    existing.data(0,0,w,h,TextureDataType.UBYTE,data);
                    return existing;
                }
                return Texture.create("RayFX "+x+"/"+y,t->{
                    t.data(data,w,h); t.minFilter(true);t.magFilter(true);
                    t.wrapS(false);t.wrapT(false);
                });
            }finally{MemoryUtil.memFree(data);}
        }
    }

    private static void normalise(float[] v,int begin,int size,Region tile,boolean inclusive){
        float u0=(tile.x&63)*4,v0=tile.y&255;
        for(int i=begin*V;i<(begin+size)*V;i+=V){
            if(((int)v[i+9]&384)==384)continue;
            v[i+7]=(v[i+7]-u0+(inclusive?.5f:0f))/tile.w;
            v[i+8]=(v[i+8]-(inclusive?v0:tile.y)+(inclusive?.5f:0f))/tile.h;
            v[i+9]=((int)v[i+9])|384;
        }
    }

    private void sprites(QueuePool<QueuedModel<?,?>> q,int start,Scope ctx){
        if(ctx.effect instanceof LensFlareEffect50 f){
            var obj=meshObj(q.get(start));
            if(obj==null || !obj.name.equals("Lens flare") || obj.meshes.length!=1)return;
            var mesh=obj.meshes[0];
            var v=mesh.vertices();
            int j=start;
            for(int i=0;i<5;i++){
                var inst=f.instances_38[i];
                if(!inst.enabled_02 || !inst.onScreen_03)continue;
                if(j>=q.size())return;
                var cmd=q.get(j++);
                int offset=(int)first.get(cmd),size=(int)count.get(cmd);
                if(obj!=meshObj(cmd) || size!=(i==0?24:6) || offset<0 || (offset+size)*V>v.length)return;
                Region tile=new Region(f.u_04[i],f.v_0e[i],f.w_18[i],f.h_22[i],f.clut_2c[i]&65535,true);
                var tex=ctx.textures.computeIfAbsent(tile,Region::read);
                if(tex==null)continue;
                normalise(v,offset,size,tile,true);
                cmd.texture(tex);
            }
            mesh.update();
            return;
        }
        boolean meteor=ctx.effect instanceof StarChildrenMeteorEffect10;
        Region tile=Region.sprite(meteor?((StarChildrenMeteorEffect10)ctx.effect).metrics_04:
                                         ((MoonlightStarsEffect18)ctx.effect).metrics_04);
        var tex=ctx.textures.computeIfAbsent(tile,Region::read);
        if(tex==null)return;
        for(int i=start;i<q.size();i++){
            var cmd=q.get(i);
            var obj=meshObj(cmd);
            if(obj==null || obj.meshes.length!=1 || !obj.name.equals(meteor?"Star Children meteor":"Generic sprite"))continue;
            var mesh=obj.meshes[0];
            var v=mesh.vertices();
            if(v.length!=4*V)continue;
            if(((int)v[9]&384)==0){
                normalise(v,0,4,tile,false);
                mesh.update();
            }
            cmd.texture(tex);
        }
    }
    // These three objects are owned and destroyed by StarChildrenImpactEffect20.
    // Material slot and tile must both match the additive 4159/7-9 TIMs.
    private static final Region BURST=new Region(800,64,64,64,0x797b,false);
    private static final Region WAVE=new Region(816,64,64,64,0x797c,false);
    private static final Region PLUME=new Region(768,128,64,64,0x797d,false);
    private void impacts(QueuePool<QueuedModel<?,?>> q,int start,Scope ctx){
        int refreshed=0;
        for(int i=start;i<q.size();i++){
            var cmd=q.get(i);
            var obj=meshObj(cmd);
            if(obj==null || obj.meshes.length!=1 || !(cmd instanceof QueuedModelBattleTmd))continue;
            var mesh=obj.meshes[0];
            if(mesh.translucencyMode()!=Translucency.B_PLUS_F || !mesh.textured())continue;
            var v=mesh.vertices();
            Region r=obj.name.startsWith("Star Children shockwave")?WAVE:
                     obj.name.startsWith("Star Children explosion")?BURST:
                     obj.name.startsWith("Star Children plume")?PLUME:null;
            if(r==null || v.length<V || (int)v[10]!=r.palette)continue;
            if(((int)v[9]&384)==0){
                boolean ok=true;
                for(int k=0;k<v.length;k+=V){
                    int u=(int)v[k+7]-(r.x&63)*4,y=(int)v[k+8]-r.y;
                    if((int)v[k+9]!=0x2c || (int)v[k+10]!=r.palette || u<0 || y<0 || u>=r.w || y>=r.h){
                        ok=false;break;
                    }
                }
                if(!ok)continue;
            }
            // The DEFF scrolls these tiles via queued VRAM copies. Read the
            // live phase once per tile per frame, before GPU.endFrame runs.
            int bit=r==WAVE?1:r==BURST?2:4;
            var tex=ctx.textures.get(r);
            if((refreshed&bit)==0){
                tex=r.read(tex);
                if(tex!=null)ctx.textures.put(r,tex);
                refreshed|=bit;
            }
            if(tex==null)continue;
            if(((int)v[9]&384)==0){
                normalise(v,0,v.length/V,r,true);
                mesh.update();
            }
            cmd.texture(tex);
        }
    }
}

