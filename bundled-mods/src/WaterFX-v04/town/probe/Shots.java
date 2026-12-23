package battleshots;
import legend.core.renderer.Texture;
import legend.game.Menus;
import legend.game.fmv.Fmv;
import legend.game.inventory.WhichMenu;
import legend.game.modding.events.RenderEvent;
import legend.game.modding.events.gamestate.NewGameEvent;
import legend.game.saves.Campaign;
import legend.game.submap.RetailSubmap;
import legend.game.submap.SMap;
import legend.game.wmap.*;
import legend.game.submap.SubmapState;
import legend.game.title.Ttle;
import legend.game.types.GameState52c;
import legend.lodmod.LodEngineStateTypes;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;
import org.lwjgl.system.MemoryUtil;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Locale;
import java.util.Scanner;

import static legend.core.GameEngine.*;
import static legend.game.EngineStates.*;
import static legend.game.Scus94491BpeSegment_8005.*;
import static legend.game.Scus94491BpeSegment_800b.*;
import static legend.lodmod.LodMod.*;
import static org.lwjgl.opengl.GL13.*;


// Private picture probe. Never shipped.
@Mod(id="battle_shots", version="^3.0.0")
public final class Shots {
    private record Stop(int cut, int scene, int marker, int[] at) {}
    private final ArrayDeque<Stop> remaining = new ArrayDeque<>();
    private Stop target;
    private final boolean world = Boolean.getBoolean("shots.world");
    private final int chapter = Integer.getInteger("shots.chapter", 0);
    private final File output = new File(System.getProperty("shots.output"));
    private volatile boolean started;
    private boolean done;
    private int ticks, waits;
    public Shots() {
        for(String stop : System.getProperty("shots.tour").split(";")) {
            var f = stop.split(":");
            remaining.add(new Stop(Integer.parseInt(f[0]), Integer.parseInt(f[1]), Integer.parseInt(f[2]),
                java.util.Arrays.stream(f[3].split(",")).mapToInt(Integer::parseInt).toArray()));
        }
        target = remaining.remove();
        EVENTS.register(this);
        Thread.ofPlatform().daemon(true).start(() -> {
            for (int i = 0; i < 450 && !started; i++) {
                try { Thread.sleep(100); } catch (InterruptedException ex) { return; }
                if (Fmv.isPlaying) RENDERER.addTask(() -> { if (!started && Fmv.isPlaying) Fmv.stop(); });
            }
        });
    }
    private void enterMap() {
        started = true;
        ticks = 0;
        bootRegistries();
        var state = new GameState52c();
        state.campaign = Campaign.create(SAVES, "Disc 1 smoke");
        campaignType = RETAIL_CAMPAIGN_TYPE;
        campaignType.get().setUpNewCampaign(state);
        EVENTS.postEvent(new NewGameEvent(state));

        state.chapterIndex_98 = chapter;
        if(world)for(int i=0;i<49;i++)
            state.scriptFlags2_bc.set(WmapStatics.wmapDestinationMarkers_800f5a6c[i].packedFlag_00,false);
        if(world)state.scriptFlags2_bc.set(target.marker,true);
        state.submapCut_a8 = target.cut;
        state.submapScene_a4 = target.scene;
        SAVES.loadGameState(state);
        campaignType.get().setUpLoadedGame(state);
        Menus.whichMenu_800bdc38 = WhichMenu.NONE_0;
        submapCut_80052c30 = target.cut;
        submapScene_80052c34 = target.scene;
        collidedPrimitiveIndex_80052c38 = target.scene;
        engineStateOnceLoaded_8004dd24 = (world?LodEngineStateTypes.WORLD_MAP:LodEngineStateTypes.SUBMAP).get();
        loadingNewGameState_800bdc34=false;
        legend.game.Scus94491BpeSegment.srand(35674);

    }

    private void still(String name) throws Exception {
        var frame = RENDERER.getLastFrame();
        int w = frame.width, h = frame.height;
        var buffer = MemoryUtil.memAlloc(w * h * 4);
        var image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        try {
            glActiveTexture(GL_TEXTURE0);
            frame.use(0);
            glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, buffer);
            int[] row = new int[w];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int pos = (y * w + x) * 4;
                    row[x] = (buffer.get(pos) & 255) << 16 | (buffer.get(pos + 1) & 255) << 8 | (buffer.get(pos + 2) & 255);
                }
                image.setRGB(0, h - y - 1, w, 1, row, 0, w);
            }
        } finally {
            MemoryUtil.memFree(buffer);
        }
        ImageIO.write(image, target.at.length > 6 ? "bmp" : "png", new File(output, target.at.length > 6 ? name.replace(".png", ".bmp") : name)); calm();
    }

    private void next(SMap map) {
        if(remaining.isEmpty()) { end(); return; }
        target = remaining.remove(); ticks = 0; waits = 0;
        hold(map, 1000); map.mapTransition(target.cut, target.scene);
    }
    // The map refuses to leave during its first ticks; keep it there while pictures are taken.
    private void hold(SMap map, int n) {
        try { var f = SMap.class.getDeclaredField("smapTicks_800c6ae0"); f.setAccessible(true); f.setInt(map, n); } catch(ReflectiveOperationException ex) { System.out.println("SKIP hold " + ex); }
    }
    // The third number of a stop scrolls the view up or down, in native pixels.
    private void scroll(SMap map) {
        if(target.marker == 0) return;
        try { for(String n : new String[] {"screenOffset_800cb568", "screenOffsetStart", "screenOffsetDest"}) { var f = SMap.class.getDeclaredField(n); f.setAccessible(true); ((org.joml.Vector2f)f.get(map)).y = target.marker; } } catch(ReflectiveOperationException ex) { System.out.println("SKIP scroll " + ex); }
    }
    private void end() {
        done = true;
        System.out.println("Water clock steadied " + steadied); System.out.println("SHOTS_END");
        PLATFORM.stop();
        Thread.ofPlatform().daemon(true).start(() -> { try { Thread.sleep(3000); } catch(Exception ex) {} System.exit(0); });
    }
    @EventListener
    public void tick(RenderEvent event) {
        if(done) return;
        if(!started) {
            if(currentEngineState_8004dd04 instanceof Ttle && ++ticks == 76) enterMap();
            return;
        }
        try {
            if(world) world(); else field();
        } catch(Exception ex) { ex.printStackTrace(); end(); }
    }
    // A slow capture must count as one ordinary tick for the water's clock.
    private void calm() {
        try {
            var s = SMap.class.getDeclaredField("submap"); s.setAccessible(true);
            var b = RetailSubmap.class.getDeclaredField("backgroundObj"); b.setAccessible(true);
            var surface = b.get(s.get(currentEngineState_8004dd04));
            for(var f : surface.getClass().getDeclaredFields()) if(f.getName().startsWith("this$")) {
                f.setAccessible(true); var town = f.get(surface);
                var last = town.getClass().getDeclaredField("last"); last.setAccessible(true);
                last.setLong(town, System.nanoTime() - 50_000_000L); steadied++;
            }
        } catch(ReflectiveOperationException ex) { System.out.println("Water clock " + ex); }
    }
    private int steadied;
    private void set(boolean on) {
        for(String n : System.getProperty("shots.effects", "").split(",")) if(!n.isEmpty()) for(var id : REGISTRIES.config) if(id.toString().equals("lod_core:" + n)) {
            CONFIG.setConfig((legend.game.saves.ConfigEntry<Boolean>)REGISTRIES.config.getEntry(id).get(), true); System.out.println("SKIP effect on " + n);
        }
        for(var id : REGISTRIES.config) if(id.toString().equals("water_fx:hd_town_water"))
            CONFIG.setConfig((legend.game.saves.ConfigEntry<Boolean>)REGISTRIES.config.getEntry(id).get(), on);
    }
    // GPU time of whole frames, switching the water on and off every 40 ticks.
    private final java.util.List<Long> on = new java.util.ArrayList<>(), off = new java.util.ArrayList<>();
    private final ArrayDeque<int[]> queries = new ArrayDeque<>();
    private boolean timing;
    private void stopTiming() {
        if(timing) org.lwjgl.opengl.GL33.glEndQuery(org.lwjgl.opengl.GL33.GL_TIME_ELAPSED);
        timing = false;
    }
    private void measure() {
        // Stop before the buffer swap, so waiting for the screen isn't counted.
        legend.core.platform.SdlWindow.beforeSwap = this::stopTiming;
        stopTiming();
        while(!queries.isEmpty() && org.lwjgl.opengl.GL33.glGetQueryObjecti(queries.peek()[0], org.lwjgl.opengl.GL33.GL_QUERY_RESULT_AVAILABLE) != 0) {
            var q = queries.remove(); long t = org.lwjgl.opengl.GL33.glGetQueryObjecti64(q[0], org.lwjgl.opengl.GL33.GL_QUERY_RESULT);
            if(q[1] >= 0) (q[1] == 1 ? on : off).add(t); org.lwjgl.opengl.GL33.glDeleteQueries(q[0]);
        }
        int part = ticks / 40, in = ticks % 40;
        if(in == 0) set(part % 2 == 0);
        if(ticks >= target.at[0] - 1) {
            var rt = Runtime.getRuntime();
            for(var l : java.util.List.of(on, off)) { java.util.Collections.sort(l);
                if(!l.isEmpty()) System.out.printf("Water GPU cut %d %s n=%d median=%.3fms p95=%.3fms heap=%dMB%n", target.cut, l == on ? "on" : "off", l.size(), l.get(l.size() / 2) / 1e6, l.get(l.size() * 95 / 100) / 1e6, (rt.totalMemory() - rt.freeMemory()) >> 20); l.clear(); }
            return;
        }
        int id = org.lwjgl.opengl.GL33.glGenQueries();
        org.lwjgl.opengl.GL33.glBeginQuery(org.lwjgl.opengl.GL33.GL_TIME_ELAPSED, id); timing = true;
        queries.add(new int[] {id, in < 8 ? -1 : part % 2 == 0 ? 1 : 0});
    }
    // Old overlay on for the first picture, off for the second; its faces are written out once.
    private void overlay() throws Exception {
        if(!Boolean.getBoolean("shots.overlay") || !(currentEngineState_8004dd04 instanceof SMap)) return;
        var s = SMap.class.getDeclaredField("submap"); s.setAccessible(true);
        var map = s.get(currentEngineState_8004dd04);
        var h = RetailSubmap.class.getDeclaredField("hasRenderer_800c6968"); h.setAccessible(true);
        if(ticks == 0) {
            set(true);
            System.out.println("WaterProbe cut " + target.cut + " renderer " + h.getBoolean(map));
            var f = RetailSubmap.class.getDeclaredField("submapModel_800d4bf8"); f.setAccessible(true);
            var model = (legend.game.types.Model124)f.get(map);
            if(h.getBoolean(map)) try(var out = new java.io.PrintWriter(new File(output, "faces" + target.cut + ".txt"))) {
                for(int i = 0; i < model.animationMetrics_d0.length; i++) out.println("A " + i + " " + model.animateTextures_ec[i] + " " + java.util.Arrays.toString(model.animationMetrics_d0[i]));
                var clut = model.clutAnimations_a4;
                if(clut != null) out.println("C " + java.util.Arrays.toString(clut.used_04) + " " + java.util.Arrays.toString(clut.clutIndex_18));
                int part = 0;
                for(var p : model.modelParts_00) {
                    var obj = (legend.game.tmd.TmdMeshObj)p.tmd_08.getObj();
                    for(int slot = 0; slot < obj.meshes.length; slot++) {
                        var v = obj.meshes[slot].vertices();
                        out.println("M " + part + " " + slot + " " + p.tmd_08.name.replace(' ', '_') + " " + p.tmd_08.n_primitive_14 + " " + obj.meshes[slot].translucencyMode() + " " + obj.meshes[slot].getClass().getSimpleName() + " " + v.length / 16);
                        for(int i = 0; i < v.length; i += 16) { var b = new StringBuilder("V"); for(int k = 0; k < 16; k++) b.append(' ').append(v[i + k]); out.println(b); }
                    }
                    part++;
                }
            }
        }
        if(ticks == target.at[0] + 2 && !Boolean.getBoolean("shots.new")) h.setBoolean(map, false); if(ticks == target.at[0] + 2 && Boolean.getBoolean("shots.new")) set(false);
    }
    private void shoot(String kind) throws Exception {
        overlay();
        if(Boolean.getBoolean("shots.perf")) measure();
        if(Boolean.getBoolean("shots.toggle")) { if(ticks == 0) set(true); if(ticks == target.at[0] + 2) set(false); }
        if(Boolean.getBoolean("shots.off")) for(var id : REGISTRIES.config) if(id.toString().equals("water_fx:hd_town_water"))
            CONFIG.setConfig((legend.game.saves.ConfigEntry<Boolean>)REGISTRIES.config.getEntry(id).get(), false);
        ticks++;
        for(int t : target.at) if(t == ticks) still(kind + target.cut + "-" + t + ".png");
    }
    private void field() throws Exception {
        if(currentEngineState_8004dd04 instanceof SMap m && submapCut_80052c30 == target.cut) { hold(m, 0); scroll(m); }
        if(!(currentEngineState_8004dd04 instanceof SMap map) || map.smapLoadingStage_800cb430 != SubmapState.RENDER_SUBMAP_12) return;
        if(submapCut_80052c30 != target.cut) {
            if(++waits > 900) { System.out.println("SKIP " + target.cut + " at " + submapCut_80052c30); next(map); return; }
            ticks = 0; hold(map, 1000); map.mapTransition(target.cut, target.scene); return;
        }
        lineup(map);
        if(Boolean.getBoolean("shots.hide")) { gameState_800babc8.indicatorsDisabled_4e3 = true; map.sobjs_800c6880[0].innerStruct_00.hidden_128 = true; }
        shoot("cut");
        if(Boolean.getBoolean("shots.actors") && ticks == target.at[0]) for(int i = 0; i < 20; i++) {
            var s = map.sobjs_800c6880[i];
            if(s == null) continue;
            var a = s.innerStruct_00;
            if(a == null || a.model_00.modelParts_00 == null) continue;
            var o = a.model_00.modelParts_00[0].tmd_08.getObj();
            System.out.println("ACTOR cut " + target.cut + " slot " + i + " hidden " + a.hidden_128 + " pos " + a.model_00.coord2_14.coord.transfer + " draw " + (o == null ? "none" : o.name));
        }
        if(ticks >= target.at[target.at.length - 1]) next(map);
    }
    /** Staged picture: shots.lineup=slot:dx:dz,... places existing scene characters beside Dart. */
    private void lineup(SMap map) {
        String l = System.getProperty("shots.lineup", "");
        if(l.isEmpty()) return;
        var dart = map.sobjs_800c6880[0].innerStruct_00;
        for(String e : l.split(",")) {
            var f = e.split(":");
            var s = map.sobjs_800c6880[Integer.parseInt(f[0])];
            if(s == null) continue;
            var a = s.innerStruct_00;
            var t = a.model_00.coord2_14;
            a.hidden_128 = false;
            t.coord.transfer.set(dart.model_00.coord2_14.coord.transfer).add(Float.parseFloat(f[1]), 0, Float.parseFloat(f[2]));
            t.transforms.rotate.y = dart.model_00.coord2_14.transforms.rotate.y;
        }
    }
    private void world() throws Exception {
        if(!(currentEngineState_8004dd04 instanceof WMap map)) return;
        if(map.wmapState_800bb10c==WmapState.INIT2) {
            submapCut_80052c30=target.cut;
            submapScene_80052c34=collidedPrimitiveIndex_80052c38=target.scene;
            loadingNewGameState_800bdc34=false;
            legend.game.Scus94491BpeSegment.srand(35674);
        }
        // Hold at the loading screen until the same map, character and
        // weather assets have finished loading for both captures.
        if(ticks==0 && (map.wmapState_800bb10c==WmapState.LOAD_BACKGROUND_OBJ||map.wmapState_800bb10c==WmapState.NOOP)) {
            try {
                var flags=WMap.class.getDeclaredField("filesLoadedFlags_800c66b8");
                flags.setAccessible(true);
                int loaded=((java.util.concurrent.atomic.AtomicInteger)flags.get(map)).get();
                map.wmapState_800bb10c=(loaded&0x117ff)==0x117ff ? WmapState.LOAD_BACKGROUND_OBJ : WmapState.NOOP;
            } catch(Exception ex) {throw new IllegalStateException(ex);}
        }
        if(map.wmapState_800bb10c != WmapState.PLAY) return;
        shoot("world");
        if(ticks >= target.at[target.at.length - 1]) end();
    }
}
