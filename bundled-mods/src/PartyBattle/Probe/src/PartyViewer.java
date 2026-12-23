package partyviewer;

import static legend.core.GameEngine.*;
import static legend.game.EngineStates.*;
import static legend.game.Graphics.*;
import static legend.game.Scus94491BpeSegment_8005.*;
import static legend.game.Scus94491BpeSegment_800b.*;
import static legend.lodmod.LodMod.*;
import static legend.game.Models.*;
import static org.lwjgl.opengl.GL11.*;
import legend.game.Menus;
import legend.game.inventory.WhichMenu;
import legend.game.modding.events.RenderEvent;
import legend.game.modding.events.gamestate.NewGameEvent;
import legend.game.modding.events.submap.SubmapObjectTextureEvent;
import legend.game.saves.Campaign;
import legend.game.submap.*;
import legend.game.title.Ttle;
import legend.game.types.*;
import legend.game.unpacker.Loader;
import legend.lodmod.LodEngineStateTypes;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;
import org.lwjgl.system.MemoryUtil;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.*;

/** Private, standalone field viewer. Never install alongside normal gameplay. */
@Mod(id="party_viewer",version="^3.0.0")
public final class PartyViewer {
    private record Source(String name, int disc, int cut, int slot, int parts, String dir, Path png) {
        static Source parse(String row) {
            String[] f=row.split("\t");
            return new Source(f[0],Integer.parseInt(f[1]),Integer.parseInt(f[2]),Integer.parseInt(f[3]),
                Integer.parseInt(f[4]),f[5],Path.of(f[6]));
        }
    }
    private static final Path out=Path.of(System.getProperty("preview.out"));
    private static final boolean revised=Boolean.getBoolean("preview.revised");
    private static final boolean retail=Boolean.getBoolean("viewer.retail");
    private static volatile boolean started;
    private static boolean staged, hidden;
    private static Source source;
    private int title, step;
    private List<Source> roster;
    private SMap state;
    private SubmapObject210 actor;
    private int initial;

    public PartyViewer() {
        EVENTS.register(this);
        if(!started) Thread.ofPlatform().daemon(true).start(()->{
            for(int n=0;n<450&&!started;n++){
                try { Thread.sleep(100); } catch(InterruptedException e){return;}
                if(legend.game.fmv.Fmv.isPlaying) {
                    RENDERER.addTask(()->{if(!started&&legend.game.fmv.Fmv.isPlaying)legend.game.fmv.Fmv.stop();});
                    return;
                }
            }
        });
    }

    // Start the same private campaign as DartCheck. Wait for field graphics initialization.
    @EventListener public void tick(RenderEvent event) throws Exception {
        if(staged) return;
        if(test && !hidden && RENDERER.window() instanceof legend.core.platform.SdlWindow window) {
            hidden=true;
            org.lwjgl.sdl.SDLVideo.SDL_HideWindow(window.getWindowPtr());
        }
        if(!started && currentEngineState_8004dd04 instanceof Ttle && ++title==76) {
            started=true;
            bootRegistries();
            var game=new GameState52c();
            game.campaign=Campaign.create(SAVES,"Party field inspection");
            campaignType=RETAIL_CAMPAIGN_TYPE;
            campaignType.get().setUpNewCampaign(game);
            EVENTS.postEvent(new NewGameEvent(game));
            game.submapCut_a8=12;
            game.submapScene_a4=15;
            for(int bit:new int[]{12,0x283,0x36,0x2a7}) game.scriptFlags2_bc.set(bit,true);
            SAVES.loadGameState(game);
            campaignType.get().setUpLoadedGame(game);
            Menus.whichMenu_800bdc38=WhichMenu.NONE_0;
            submapCut_80052c30=12;
            submapScene_80052c34=15;
            collidedPrimitiveIndex_80052c38=15;
            engineStateOnceLoaded_8004dd24=LodEngineStateTypes.SUBMAP.get();
        }
        if(started && currentEngineState_8004dd04 instanceof SMap map && map.smapLoadingStage_800cb430==SubmapState.RENDER_SUBMAP_12) {
            staged=true;
            state=map;
            roster=Files.readAllLines(out.resolve("sources.tsv")).stream().map(Source::parse).toList();
            CONFIG.setConfig(legend.game.modding.coremod.CoreMod.RESOLUTION_CONFIG.get(),legend.core.renderer.Resolution._1440);
            RENDERER.updateResolution();
            // Use a tighter camera, keeping the subject beyond SC's H/2 near plane.
            RENDERER.getPerspectiveProjection().scale(2f,2f,1f);
            listen(); RENDERER.setRenderCallback(this::stage);
        }
    }

    // Force the same reference atlas on both passes. Only the production loader can change the mesh.
    @EventListener public void atlas(SubmapObjectTextureEvent event) throws Exception {
        if(retail || source==null || event.submapCut!=source.cut || event.disk!=source.disc) return;
        byte[] bytes=Files.readAllBytes(source.png);
        event.textures.put(source.slot,b->{
            var buf=MemoryUtil.memAlloc(bytes.length);
            try {
                b.png(buf.put(bytes).flip());
                b.minFilter(true); b.magFilter(true); b.wrapS(false); b.wrapT(false);
            } finally { MemoryUtil.memFree(buf); }
        });
    }

    private void prepare() throws Exception {
        legend.game.DrgnFiles.drgnBinIndex_800bc058=source.disc;
        submapCut_80052c30=source.cut;
        var map=new RetailSubmap(state,source.cut,new NewRootStruct(Loader.loadFileSync("SUBMAP/NEWROOT.RDT")),
            new Vector2f(),new CollisionGeometry(state));
        state.submap=map;
        String dir=source.dir;
        int split=dir.lastIndexOf('/');
        String scripts=dir.substring(0,split+1)+(Integer.parseInt(dir.substring(split+1))+1);
        // Keep the engine's own MRG alias resolution, script/animation tables and texture event.
        var init=RetailSubmap.class.getDeclaredMethod("prepareSobjs",List.class,List.class,List.class);
        init.setAccessible(true);
        init.invoke(map,Loader.loadDirectorySync(dir),Loader.loadDirectorySync(scripts),Loader.loadDirectorySync(dir+"/textures"));
        var object=map.objects.get(source.slot);
        actor=object.constructor.apply(source.name);
        actor.sobjIndex_12e=actor.sobjIndex_130=source.slot;
        var model=actor.model_00;
        model.uvAdjustments_9d=map.uvAdjustments.get(source.slot);
        initModel(model,object.model,object.animations.getFirst());
        map.prepareSobjModel(actor);
        if(model.partCount_98!=source.parts || (retail ? actor.texture!=null : actor.texture==null || actor.texture.height!=2048))
            throw new IllegalStateException("Unexpected original part count or missing 2K override");
        GPU.updateVramTexture();
        EVENTS.postEvent(new RenderEvent());
        requireDraws();

        // Fit the stock vertices, never the candidate silhouette. This guarantees matched scale.
        var min=new Vector3f(Float.POSITIVE_INFINITY);
        var max=new Vector3f(Float.NEGATIVE_INFINITY);
        var p=new Vector3f();
        for(var part:model.modelParts_00) {
            var m=part.coord2_04.coord;
            for(var v:part.tmd_08.vert_top_00){
                m.transform(v,p).add(m.transfer);
                min.min(p); max.max(p);
            }
        }
        RENDERER.camera().getView().identity();
        // Neutral key, fill and edge light. Retain the field shader and its ambient term.
        light(0,.55f,.74f,1f,.56f);
        light(1,-.85f,.10f,.65f,.21f);
        light(2,-.58f,.66f,-.72f,.35f);
        GTE.setProjectionPlaneDistance(1400f);
        GTE.setScreenOffset(0,0);
        float z=(max.y-min.y)*2800/203;
        model.coord2_14.coord.transfer.set(-(min.x+max.x)/2,-(min.y+max.y)/2,z-(min.z+max.z)/2);
        model.coord2_14.transforms.rotate.zero();
        applyModelRotationAndScale(model);
        center.set(model.coord2_14.coord.transfer); span=max.y-min.y;
        System.out.printf(Locale.ROOT,"PARTY_READY %s disc=%d cut=%d slot=%d parts=%d atlas=%dx%d depth=%.3f key0=%08x draw=%s%n",
            source.name,source.disc,source.cut,source.slot,model.partCount_98,retail?0:actor.texture.width,retail?0:actor.texture.height,z,initial,
            model.modelParts_00[0].tmd_08.getObj().getClass().getName());
    }

    private void light(int id,float x,float y,float z,float brightness) {
        var light=new GsF_LIGHT();
        light.direction_00.set(x,y,z);
        light.r_0c=light.g_0d=light.b_0e=brightness;
        GsSetFlatLight(id,light);
    }

    private void requireDraws(){
        int i=0;
        for(var p:actor.model_00.modelParts_00) {
            var draw=p.tmd_08.getObj();
            if(revised!=draw.getClass().getName().equals(source.name.equals("Dart")?"seraphim.dart.GlobalDart$Draw":"seraphim.party.PartyField$Draw") ||
               revised && !draw.name.equals("HD "+source.name+" "+i+" material"))
                throw new IllegalStateException("Unexpected draw "+i+" "+draw.name);
            i++;
        }
    }

    private final boolean test=Boolean.getBoolean("viewer.test");
    private int index=-1, desired=0, steps=0;
    private boolean walk=false, changeMotion=false;
    private final Vector3f center=new Vector3f();
    private float span, yaw=0, zoom=1;
    private void listen(){
        RENDERER.window().events().onKeyPress((win,key,sc,mods,repeat)->{
            switch(key) {
            case LEFT -> { if(!repeat)desired=Math.floorMod(desired-1,roster.size()); }
            case RIGHT -> { if(!repeat)desired=(desired+1)%roster.size(); }
            case A -> yaw-=.115f;
            case D -> yaw+=.115f;
            case W, UP -> zoom=Math.min(3.6f,zoom+.11f);
            case S, DOWN -> zoom=Math.max(.68f,zoom-.11f);
            case SPACE -> { if(!repeat)changeMotion=true; }
            case F -> { if(!repeat)zoom=zoom<2?3.1f:1f; }
            case R -> { yaw=0;zoom=1; }
            case ESCAPE -> win.close();
            default -> {}
            }
        });
    }
    private void caption() {
        RENDERER.window().setTitle("Severed Chains    /    "+source.name+"   "+(index+1)+" of "+roster.size()+
            "     |     Left / Right   Character       A / D   Turn       F   Face       W / S   Zoom       Space   "+(walk?"Idle":"Walk")+"       R   Reset");
    }
    private void stage(){
        try {
            glClearColor(.153f,.169f,.192f,1);
            if(index!=desired) {
                if(actor!=null) {
                    for(var p:actor.model_00.modelParts_00) p.tmd_08.getObj().delete();
                    if(actor.texture!=null)actor.texture.delete();
                }
                index=desired;source=roster.get(index);
                prepare();walk=false;step=0;caption();
            }
            var model=actor.model_00;
            if(changeMotion) {
                changeMotion=false;walk=!walk;
                loadModelStandardAnimation(model,state.submap.objects.get(source.slot).animations.get(walk?1:0));
                caption();
            }
            if(step%2==0&&walk)animateModel(model,2);
            model.coord2_14.transforms.rotate.y=yaw;
            model.coord2_14.coord.transfer.set(center);
            // Dolly through the lens, keeping the model behind the engine clipping plane.
            RENDERER.updateProjections();
            RENDERER.getPerspectiveProjection().scale(2f*zoom,2f*zoom,1f);
            model.coord2_14.coord.transfer.y+=span*.56f*Math.max(0f,1f-1f/zoom);
            applyModelRotationAndScale(model);
            GsSwapDispBuff();
            GTE.setBackgroundColour(.5f,.5f,.5f);
            state.renderSmapModel(model,actor.texture);
            if(++step%50==0)caption();
            if(test) {
                if(step==2)yaw=.5f;
                if(step==8){snap("Idle");}
                if(step==9)changeMotion=true;
                if(step==26)snap("Walk");
                if(step==27)yaw=(float)Math.PI-.4f;
                if(step==32)snap("Back");
                if(step==33){
                    System.out.println("VIEWED "+source.name);
                    if(++steps==roster.size()){System.out.println("SHOTS_END");RENDERER.window().close();return;}
                    zoom=1f;yaw=0;desired=(desired+1)%roster.size();
                }
            }
        }catch(Throwable failure){
            failure.printStackTrace();RENDERER.window().close();
        }
    }
    private void snap(String label)throws Exception{
        var t=RENDERER.getLastFrame();
        int w=t.width,h=t.height;
        var b=MemoryUtil.memAlloc(w*h*4);
        try {
            org.lwjgl.opengl.GL13.glActiveTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);
            t.use(0);
            glGetTexImage(GL_TEXTURE_2D,0,GL_RGBA,GL_UNSIGNED_BYTE,b);
            var img=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
            int[] pixels=((java.awt.image.DataBufferInt)img.getRaster().getDataBuffer()).getData();
            for(int k=0;k<pixels.length;k++)pixels[(h-1-k/w)*w+k%w]=(b.get(k*4)&255)<<16|(b.get(k*4+1)&255)<<8|(b.get(k*4+2)&255);
            javax.imageio.ImageIO.write(img,"png",out.resolve(source.name+"-"+label+".png").toFile());
        } finally { MemoryUtil.memFree(b); }
    }
}

