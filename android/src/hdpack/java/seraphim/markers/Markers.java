package seraphim.markers;
import legend.game.submap.*;
import legend.game.modding.events.RenderEvent;
import static legend.core.GameEngine.*;
import static legend.game.EngineStates.currentEngineState_8004dd04;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;
import java.util.*;
import legend.core.gte.MV;
import legend.core.renderer.*;
@Mod(id="hd_markers",version="^3.0.0")
public class Markers {
 public Markers(){EVENTS.register(this);}
 private HD active;
 private java.lang.ref.WeakReference<SMap> last=new java.lang.ref.WeakReference<>(null);
 @EventListener public void tick(RenderEvent event) throws Exception {
  if(currentEngineState_8004dd04 instanceof SMap m && m!=last.get()){
   var f=SMap.class.getDeclaredField("mapIndicator");f.setAccessible(true);
   active=null;
   if(f.get(m).getClass()==MapIndicator.class){active=new HD();f.set(m,active);System.out.println("HD markers enabled");}
   last=new java.lang.ref.WeakReference<>(m);
  }
  if(active!=null && currentEngineState_8004dd04 instanceof SMap m && m.smapLoadingStage_800cb430==SubmapState.RENDER_SUBMAP_12)
   active.advance(CONFIG.getConfig(legend.game.modding.coremod.CoreMod.REDUCE_MOTION_FLASHING_CONFIG.get()));
 }
 static class HD extends MapIndicator {
  private final Map<Long,Obj> meshes=new HashMap<>();
  private final MV transform=new MV();
  // Render ticks per revolution at 60 Hz.
  private static final int PLAYER_PERIOD=96, LOCATION_PERIOD=88;
  private static int period(boolean player){return player?PLAYER_PERIOD:LOCATION_PERIOD;}
  private int tick;
  private static final boolean TEST=Boolean.getBoolean("marker.test");
  private int flags;
  void advance(boolean reduced){
   if(TEST && flags!=0)System.out.println("SPIN "+tick+" "+flags+" "+RENDERER.window().getFpsLimit());
   flags=0;
   tick=reduced?0:(tick+1)%(PLAYER_PERIOD*LOCATION_PERIOD);
  }
  private static void vertex(PolyBuilder p,float x,float y,int a,int b,float mix,float light){
   float k=light/31f;
   float l=(1-mix)*k, r=mix*k;
   p.addVertex(x,y,0).rgb(Math.min(1,(a&31)*l+(b&31)*r),
     Math.min(1,((a>>5)&31)*l+((b>>5)&31)*r),Math.min(1,((a>>10)&31)*l+((b>>10)&31)*r));
  }
  private static Obj build(boolean player,int phase,int edge,int bright,int dark){
   PolyBuilder p=new PolyBuilder(player?"HD player":"HD location").disableBackfaceCulling();
   double angle=phase*2.0*Math.PI/period(player);
   float c=(float)Math.cos(angle), s=(float)Math.sin(angle);
   float x=player?7.5f:3.5f;
   float w=(float)Math.hypot(x*c,(player?1.45f:1.12f)*s);
   float top=player?0:2, h=player?15:11;
   float inset=(player?1:.72f)*(.65f+.35f*w/x);
   float inner=w-inset*(float)Math.hypot(w,h)/h-w*inset/h;
   float bottom=top+h, tip=top+inset+h*inner/w;
   float[] xs={x-w,x+w,x,x-inner,x+inner,x};
   float[] ys={top,top,bottom,top+inset,top+inset,tip};
   for(int i=0;i<3;i++){
    int j=(i+1)%3;
    for(int k:new int[]{i,j,j+3,i,j+3,i+3})vertex(p,xs[k],ys[k],edge,edge,0,k<3?1f:.89f);
   }
   // The reflected light sweeps across both faces without a palette jump at the seam.
   float shade=player?.68f+.24f*(2*s*c)-.05f*c:.5f-.49f*c+.07f*s;
   float glint=.13f*s;
   vertex(p,xs[3],ys[3],bright,dark,shade,1+glint);
   vertex(p,xs[4],ys[4],bright,dark,shade,1-glint);
   vertex(p,xs[5],ys[5],bright,dark,shade,player?.92f:.53f);
   if(TEST)System.out.println("POSE "+player+" "+phase+" "+w+" "+shade+" "+x);
   return p.build();
  }
  private void draw(boolean player,float x,float y,float z,float r,float g,float b,int cx,int cy){
   int phase=tick%period(player);
   int edge=GPU.getPixel15(cx+(player?1:15),cy)&32767;
   int bright=GPU.getPixel15(cx+1,cy)&32767;
   int dark=GPU.getPixel15(cx+(player?13:7),cy)&32767;
   long key=((long)edge<<38)|((long)bright<<23)|((long)dark<<8)|(player?128:0)|phase;
   Obj mesh=meshes.get(key);
   if(mesh==null){mesh=build(player,phase,edge,bright,dark);meshes.put(key,mesh);}
   if(TEST)flags|=player?1:cy==274?2:cy==273?4:8;
   transform.transfer.set(x,y,z);
   RENDERER.queueOrthoModel(mesh,transform,QueuedModelStandard.class).colour(r,g,b);
  }
  @Override public void renderPlayerIndicator(float x,float y,float z,float r,float g,float b,int cx,int cy,int u,int v){
   if(v==96 && u>=0 && u<=176 && u%16==0)draw(true,x,y,z,r,g,b,cx,cy);
   else super.renderPlayerIndicator(x,y,z,r,g,b,cx,cy,u,v);
  }
  @Override public void renderDoorIndicator(float x,float y,float z,float r,float g,float b,int cx,int cy,int u,int v){
   if(v==0 && u>=128 && u<=176 && u%8==0)draw(false,x,y,z,r,g,b,cx,cy);
   else super.renderDoorIndicator(x,y,z,r,g,b,cx,cy,u,v);
  }
  @Override public void destroy(){
   super.destroy();
   meshes.values().forEach(Obj::delete);
   meshes.clear();
  }
 }
}



