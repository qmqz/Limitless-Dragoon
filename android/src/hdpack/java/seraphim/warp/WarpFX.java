package seraphim.warp;

import java.io.DataInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import legend.core.renderer.*;
import legend.game.modding.events.RenderEvent;
import legend.game.wmap.WMap;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;
import org.lwjgl.system.MemoryUtil;
import org.joml.Vector3f;
import seraphim.pixel.Art.Access;

import static legend.core.GameEngine.RENDERER;
import static legend.game.EngineStates.currentEngineState_8004dd04;

/** Original frame selection, tint, geometry, z and fade remain WMap's.
 *  Only the selected frames of DRGN0/5695/0 are resolved on private textures. */
@Mod(id="warp_fx",version="^3.0.0")
public final class WarpFX {
    private static final Logger LOG=LogManager.getLogger(WarpFX.class);
    private static final int STRIDE=16;
    private final Map<String,Texture> textures=new HashMap<>();
    private final Set<String> reported=new HashSet<>();
    private final Map<Mesh,Material> bound=new java.util.WeakHashMap<>();
    private Access batch,obj,start,count,colour;
    private float zoomLight;
    private WMap current;
    private record Material(String key,Texture[] frames,boolean additive,boolean half) {}

    public WarpFX(){
        try {
            batch=new Access(RenderEngine.class,"mainBatch",RenderBatch.class);
            obj=new Access(QueuedModel.class,"obj",Obj.class);
            start=new Access(QueuedModel.class,"startVertex",int.class);
            count=new Access(QueuedModel.class,"vertexCount",int.class);
            colour=new Access(QueuedModel.class,"colour",Vector3f.class);
            legend.core.GameEngine.EVENTS.register(this);
        }catch(ReflectiveOperationException|RuntimeException ex){
            LOG.warn("Unsupported renderer, keeping original world markers",ex);
        }
    }
    private Texture texture(String key)throws IOException {
        var live=textures.get(key);
        if(live!=null)return live;
        var bytes=WarpFX.class.getResourceAsStream(key+".rgba");
        if(bytes==null)throw new IOException(key);
        try(var in=new DataInputStream(bytes)){
            int w=in.readUnsignedShort(),h=in.readUnsignedShort();
            if(w<=0||w>1024||h<=0||h>1024)throw new IOException(key);
            byte[] raw=new byte[w*h*4];
            in.readFully(raw);
            var pixels=MemoryUtil.memAlloc(raw.length);
            try{
                pixels.put(raw).flip();
                var tex=Texture.create("WarpFX "+key,b->{
                    b.data(pixels,w,h);
                    b.minFilter(true); b.magFilter(true);
                    b.wrapS(false); b.wrapT(false);
                });
                tex.persistent=true;
                textures.put(key,tex);
                return tex;
            }finally{MemoryUtil.memFree(pixels);}
        }
    }
    private Material adapt(Mesh mesh,String name)throws IOException{
        float[] v=mesh.vertices();
        if(v.length<4*STRIDE||v.length%(4*STRIDE)!=0||((int)v[9]&0x19f)!=26)return null;
        int n=v.length/(4*STRIDE);
        String family;
        boolean additive=false,half=false;
        int frames,base=0;
        if(name.equals("PathBigDot")) {family="dot";frames=4;additive=true;}
        else if(name.startsWith("CoolonPlaceMarker (index ")) {family="dot";frames=1;additive=true;base=(int)v[7]/16;if(base<0||base>2)return null;}
        else if(name.startsWith("MapArrow (index ")) {family="arrow";frames=1;base=(int)v[7]/16;if(base<0||base>7)return null;}
        else if(name.equals("CoolonIcon")) {family="coolon";frames=4;}
        else if(name.equals("QueenFuryIcon")) {family="fury";frames=5;}
        // The HD names are in English. A language disc brings its own.
        else if(name.equals("WmapName")) {if(legend.game.i18n.DiscLanguage.isActive())return null;family="name";frames=1;base=(int)v[8]/24;if(base<0||base>7)return null;}
        else if(name.equals("ZoomOverlayTranslucent")) {family="zoom";frames=2;half=true;}
        else if(name.equals("ZoomOverlayOpaque")) {family="zoom";frames=5;base=2;}
        else return null;
        if(n!=frames)return null;
        var images=new Texture[n];
        // Verify all submitted retail UVs, palette rows and tpages before
        // adapting any vertex. Every animation cell has its own clamp border.
        for(int i=0;i<n;i++){
            int frame=base+i,u=16*frame,y=0,w=16,h=16,row=496;
            switch(family){
                case "arrow" -> y=32;
                case "coolon" -> {u=32*frame;y=128;w=32;row=506;}
                case "fury" -> {u=24*frame;y=144;w=23;h=24;row=507;}
                case "name" -> {u=128;y=24*frame;w=128;h=24;row=497;}
                case "zoom" -> {
                    row=frame<5?502:503;
                    w=frame<5?32:16;
                    u=switch(frame){case 0,1,4->96;case 6->80;default->64;};
                    y=switch(frame){case 0,1,3->16;case 2,4->0;default->48;};
                }
            }
            for(int corner=0;corner<4;corner++){
                int j=(4*i+corner)*STRIDE;
                if(v[j+7]!=u+(corner>=2?w:0)||v[j+8]!=y+((corner&1)==1?h:0)||
                    ((int)v[j+9]&0x19f)!=26||v[j+10]!=(row*64+40))return null;
            }
            images[i]=texture(family+frame);
        }
        for(int j=0;j<v.length;j+=STRIDE){
            int c=j/STRIDE%4;
            v[j+7]=c/2;v[j+8]=c%2;
            v[j+9]=(int)v[j+9]|0x180;
            // Monochrome QuadBuilder cells carry a zero in the unused
            // colour-alpha slot. Enable coverage for the texture-alpha pass.
            v[j+14]=1;
        }
        mesh.update();
        Material material=new Material(family+base,images,additive,half);
        bound.put(mesh,material);
        return material;
    }
    private void bind(QueuedModel<?,?> q,boolean ortho)throws IOException{
        if(!(q instanceof QueuedModelStandard model)||!(obj.get(q) instanceof MeshObj o)||o.meshes.length!=1)return;
        if(!ortho&&!o.name.equals("PathBigDot"))return;
        Mesh mesh=o.meshes[0];
        Material m=bound.get(mesh);
        if(m==null){
            if(ortho&&!o.name.startsWith("MapArrow")&&!o.name.startsWith("Coolon")&&!o.name.startsWith("ZoomOverlay")
                &&!o.name.equals("QueenFuryIcon")&&!o.name.equals("WmapName"))return;
            m=adapt(mesh,o.name);
            if(m==null){
                if(Boolean.getBoolean("disc1.smoke")&&reported.add("skip "+o.name))
                    LOG.info("WarpFX bypass {} {}",o.name,java.util.Arrays.toString(java.util.Arrays.copyOf(mesh.vertices(),16)));
                return;
            }
        }
        // acquire() resets count but leaves the previous draw's start in
        // the pool. A zero count means whole mesh regardless of that value.
        int length=(int)count.get(q),s=length==0?0:(int)start.get(q);
        if(s<0||s%4!=0||s/4>=m.frames.length||length!=4&&m.frames.length!=1)return;
        // ZoomOverlay queues both walls at map brightness, then the three
        // plates and two keys. Only the selected plate has the exact 8x
        // multiplier. Preserve its fade, keeping headroom for the glass.
        if(m.half)zoomLight=((Vector3f)colour.get(q)).x;
        if(m.key.equals("zoom2")&&s<12&&zoomLight>0f
                &&((Vector3f)colour.get(q)).x==8f*zoomLight)
            model.monochrome(2f*zoomLight);
        model.texture(m.frames[s/4]);
        if(!m.additive&&!m.half)model.translucency(Translucency.HALF_B_PLUS_HALF_F);
        model.alpha(m.half?.5f:1f).useTextureAlpha();
        if(Boolean.getBoolean("disc1.smoke")&&reported.add(o.name+" "+s))LOG.info("WarpFX bound {} {}",o.name,s);
    }
    @EventListener public void tick(RenderEvent event){
        WMap active=currentEngineState_8004dd04 instanceof WMap map?map:null;
        if(active!=current){
            for(Texture t:textures.values())t.delete();
            textures.clear();bound.clear();reported.clear();current=active;
        }
        if(active==null)return;
        var queue=(RenderBatch)batch.get(RENDERER);
        try{
            for(int i=0;i<queue.modelPool.size();i++)bind(queue.modelPool.get(i),false);
            zoomLight=0f;
            for(int i=0;i<queue.orthoPool.size();i++)bind(queue.orthoPool.get(i),true);
        }catch(IOException|RuntimeException ex){
            if(reported.add("error"))LOG.warn("WarpFX could not resolve marker",ex);
        }
    }
}
