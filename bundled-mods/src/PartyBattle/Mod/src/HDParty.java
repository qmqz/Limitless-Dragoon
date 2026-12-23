package seraphim.party;

import legend.core.GameEngine;
import legend.core.renderer.MeshObj;
import legend.core.renderer.Obj;
import legend.core.renderer.Texture;
import legend.game.modding.events.RenderEvent;
import legend.game.modding.events.submap.SubmapObjectTextureEvent;
import legend.game.saves.ConfigRegistryEvent;
import legend.game.scripting.ScriptLifecycleEvent;
import legend.game.submap.RetailSubmap;
import legend.game.submap.SMap;
import legend.game.submap.SubmapObject210;
import legend.game.tim.Tim;
import legend.game.tmd.TmdObjLoader;
import legend.game.tmd.TmdObjTable1c;
import legend.game.tmd.UvAdjustmentMetrics14;
import legend.game.types.CContainer;
import legend.game.unpacker.FileData;
import legend.game.unpacker.Loader;
import legend.game.wmap.WMap;
import legend.game.wmap.WMapModelAndAnimData258;
import legend.lodmod.characters.DartTemplate;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.charset.StandardCharsets;
import java.util.*;

import static legend.game.EngineStates.currentEngineState_8004dd04;
import static legend.game.Scus94491BpeSegment_800b.gameState_800babc8;

/**
 * Draws the party with their battle models outside battle. Only the drawn mesh of a recognised retail model is replaced.
 * Animation, lighting, visibility, collision and scripts stay the engine's. The retail mesh is kept inside the replacement,
 * so the option can switch between the two at any time.
 */
@Mod(id = "party_field", version = "^3.0.0")
public final class HDParty {
    private static final Logger LOG = LogManager.getLogger(HDParty.class);

    /** Drawn meshes read this. Changed once per frame. */
    static volatile boolean enabled = true;

    /** parts[i] with no primitives draws nothing. */
    private record Asset(String name, TmdObjTable1c[] parts, byte[] png) {}
    private record Scene(RetailSubmap map, Map<TmdObjTable1c, Target> byFirstPart) {}

    private static final class Target {
        final String label;
        final TmdObjTable1c[] retail;
        final Asset asset;
        final DartLayout dart;
        boolean failed;
        Target(String label, TmdObjTable1c[] retail, Asset asset, DartLayout dart) {
            this.label = label; this.retail = retail; this.asset = asset; this.dart = dart;
        }
        int source(int channel) { return dart == null ? channel : dart.source(channel); }
    }

    private final VarHandle drawObject, textures, worldData;
    private final Map<RetailKey, Asset> routes = new HashMap<>();
    private volatile Asset dart;
    private boolean loaded, unsupported;
    private volatile Scene scene;
    private TmdObjTable1c worldChecked;

    public HDParty() {
        GameEngine.EVENTS.register(this);
        VarHandle draw = null, tims = null, world = null;
        try {
            draw = access(TmdObjTable1c.class, "obj", Obj.class);
            tims = access(RetailSubmap.class, "pxls", List.class);
            world = access(WMap.class, "modelAndAnimData_800c66a8", WMapModelAndAnimData258.class);
        } catch(ReflectiveOperationException | RuntimeException ex) {
            LOG.error("HD party models are off, the original models stay", ex);
            unsupported = true;
        }
        drawObject = draw;
        textures = tims;
        worldData = world;
    }

    private static VarHandle access(Class<?> owner, String name, Class<?> type) throws ReflectiveOperationException {
        return MethodHandles.privateLookupIn(owner, MethodHandles.lookup()).findVarHandle(owner, name, type);
    }

    private static byte[] read(String file) throws IOException {
        try(var input = HDParty.class.getResourceAsStream(file)) {
            if(input == null) throw new IOException("Missing " + file);
            return input.readAllBytes();
        }
    }

    /** Puts back the bytes that our models share with the player's own game files (tools/hdpack/strip_models.py). */
    static byte[] model(String file) throws IOException {
        var in = java.nio.ByteBuffer.wrap(read(file));
        var out = java.nio.ByteBuffer.allocate(in.getInt());
        int check = in.getInt();
        var originals = new FileData[in.get()];
        for(int i = 0; i < originals.length; i++) {
            var name = new byte[in.getShort()];
            in.get(name);
            originals[i] = Loader.loadFileSync(new String(name, StandardCharsets.UTF_8));
        }
        while(in.hasRemaining()) {
            int source = in.get() & 255, offset = in.getInt(), length = in.getShort() & 0xffff;
            if(source == 255) {
                out.put(out.position(), in, in.position(), length);
                in.position(in.position() + length);
                out.position(out.position() + length);
            } else for(int i = 0; i < length; i++) out.put(originals[source].readByte(offset + i));
        }
        var crc = new java.util.zip.CRC32();
        crc.update(out.array());
        if((int)crc.getValue() != check) throw new IOException("Cannot rebuild " + file);
        return out.array();
    }

    private static TmdObjTable1c[] parts(String file) throws IOException {
        var parts = new CContainer(file, new FileData(model(file))).tmdPtr_00.tmd.objTable;
        for(var part : parts) {
            // Positions are stored as 8.8 fixed point
            for(var p : part.vert_top_00) p.mul(1f / 256);
            for(var group : part.primitives_10)
                if((group.header() & 0x04000000) != 0) UvAdjustmentMetrics14.PNG.apply(group);
        }
        return parts;
    }

    private static Asset asset(String name) throws IOException {
        return new Asset(name, parts(name + ".model"), read(name + ".png"));
    }

    /**
     * The models need the player's own game files. Mods start before a new player's discs have been unpacked,
     * so the models are loaded when a scene first asks for them.
     */
    private synchronized boolean ready() {
        if(!loaded && !unsupported) {
            loaded = true;
            try {
                load();
            } catch(IOException | RuntimeException ex) {
                LOG.error("HD party models are off, the original models stay", ex);
                routes.clear();
                dart = null;
            }
        }
        return dart != null;
    }

    private void load() throws IOException {
        dart = asset("Dart");
        if(dart.parts.length != 16) throw new IOException("Wrong part count for Dart");
        var assets = new HashMap<String, Asset>();
        for(String line : new String(read("routes.txt"), StandardCharsets.US_ASCII).lines().toList()) {
            var f = line.split(" ");
            var asset = assets.get(f[0]);
            if(asset == null) {
                asset = asset(f[0]);
                if(asset.parts.length != Integer.parseInt(f[1])) throw new IOException("Wrong part count for " + f[0]);
                assets.put(f[0], asset);
            }
            routes.put(new RetailKey(f[2], f[3]), asset);
        }
    }

    @EventListener public void registerConfig(ConfigRegistryEvent event) {
        HDPartyConfigs.register(event);
    }

    /** Runs before the engine packs the textures, so models and textures can be compared with the retail ones. */
    @EventListener @SuppressWarnings("unchecked")
    public void field(SubmapObjectTextureEvent event) {
        scene = null;
        if(!(event.getSubmap() instanceof RetailSubmap map) || !ready()) return;
        var tims = (List<Tim>)textures.get(map);
        var actors = new IdentityHashMap<TmdObjTable1c, Target>();
        var unsafe = Collections.newSetFromMap(new IdentityHashMap<TmdObjTable1c, Boolean>());
        for(int i = 0; i < map.objects.size(); i++) {
            var object = map.objects.get(i);
            if(object.model == null) continue;
            var parts = object.model.tmdPtr_00.tmd.objTable;
            if(parts.length == 0 || unsafe.contains(parts[0])) continue;
            var anim = object.animations.isEmpty() ? null : object.animations.getFirst();
            if(anim == null || anim.modelPartCount_0c != parts.length) continue;

            var label = "disc %d cut %03d slot %d".formatted(event.disk, event.submapCut, i);
            var layout = DartLayout.identify(parts);
            if(layout != null) {
                actors.putIfAbsent(parts[0], new Target(label, parts, dart, layout));
                continue;
            }

            var tim = i < tims.size() ? tims.get(i) : null;
            var asset = tim == null ? null : routes.get(RetailKey.of(parts, tim.getData().getBytes()));
            var prior = actors.get(parts[0]);
            if(asset == null || asset.parts.length != parts.length || prior != null && prior.asset != asset) {
                // Slots can share one model. If any of them wears an unknown texture, leave the model alone.
                unsafe.add(parts[0]);
                actors.remove(parts[0]);
                continue;
            }
            actors.putIfAbsent(parts[0], new Target(label, parts, asset, null));
        }
        scene = new Scene(map, actors);
    }

    @EventListener public void render(RenderEvent event) {
        if(currentEngineState_8004dd04 instanceof SMap map) {
            if(!ready()) return;
            enabled = HDPartyConfigs.hdParty();
            worldChecked = null;
            var active = scene;
            if(active != null && map.submap == active.map)
                for(var target : active.byFirstPart.values()) attach(target);
        } else if(currentEngineState_8004dd04 instanceof WMap world) {
            if(!ready()) return;
            enabled = HDPartyConfigs.hdParty();
            scene = null;
            world(world);
        }
    }

    private void world(WMap world) {
        var data = (WMapModelAndAnimData258)worldData.get(world);
        var player = data == null ? null : data.models_0c[0];
        if(player == null || player.modelParts_00 == null || player.modelParts_00.length != 15) return;
        var first = player.modelParts_00[0].tmd_08;
        if(first == null || first == worldChecked || drawObject.get(first) == null) return;
        worldChecked = first;
        var leader = gameState_800babc8.getCharacterBySlot(0);
        if(leader == null || !(leader.template instanceof DartTemplate)) return;
        var parts = new TmdObjTable1c[15];
        for(int i = 0; i < parts.length; i++) parts[i] = player.modelParts_00[i].tmd_08;
        if(DartLayout.isWorldMap(parts)) attach(new Target("world map", parts, dart, DartLayout.STANDARD));
    }

    /**
     * Scripts can swap an actor's model or release a shared mesh after RenderEvent. If a visible actor still needs a
     * released mesh, have the engine build the retail one again and wrap it.
     */
    @EventListener public void beforeRender(ScriptLifecycleEvent event) {
        var active = scene;
        if(active == null || event.getLifecycle() != ScriptLifecycleEvent.Lifecycle.PRE_RENDER_CALLBACK ||
            !(currentEngineState_8004dd04 instanceof SMap map) || map.submap != active.map) return;
        var state = GameEngine.SCRIPTS.getState(event.scriptIndex);
        if(state == null || !(state.innerStruct_00 instanceof SubmapObject210 actor) || actor.hidden_128) return;
        var parts = actor.model_00.modelParts_00;
        if(parts == null || parts.length == 0) return;
        if(actor.texture != null && drawObject.get(parts[0].tmd_08) == null) {
            // Any actor, not only the party: the engine's own fallback forgets the size of a replaced texture and crashes
            active.map.prepareSobjModel(actor);
            LOG.info("HD party | restored a released model on slot {}", actor.sobjIndex_12e);
        }
        var target = active.byFirstPart.get(parts[0].tmd_08);
        if(target == null || target.failed || parts.length != target.retail.length || drawObject.get(parts[0].tmd_08) instanceof Draw) return;
        for(int i = 0; i < parts.length; i++) if(parts[i].tmd_08 != target.retail[i]) return;
        if(drawObject.get(parts[0].tmd_08) == null) active.map.prepareSobjModel(actor);
        attach(target);
    }

    private static Texture texture(String name, byte[] png) {
        return Texture.create(name, builder -> {
            var bytes = MemoryUtil.memAlloc(png.length);
            try {
                builder.png(bytes.put(png).flip());
                // Eyes and mouths are cut-outs. Smoothing them against the empty texels around them draws dark dots.
                builder.minFilter(false); builder.magFilter(false);
                builder.wrapS(false); builder.wrapT(false);
            } finally { MemoryUtil.memFree(bytes); }
        });
    }

    private void attach(Target target) {
        var parts = target.retail;
        if(target.failed || drawObject.get(parts[0]) instanceof Draw) return;
        for(var part : parts) if(!(drawObject.get(part) instanceof MeshObj)) return;

        var asset = target.asset;
        var draws = new Draw[parts.length];
        Texture atlas = null;
        try {
            atlas = texture("HD " + asset.name + " atlas", asset.png);
            for(int i = 0; i < parts.length; i++) {
                int source = target.source(i);
                if(source < 0) continue; // a prop that belongs to the scene
                var part = asset.parts[source];
                var mesh = part.n_primitive_14 == 0 ? null : TmdObjLoader.fromObjTable("HD " + asset.name + " " + i, part, 0, 256, 256);
                draws[i] = new Draw("HD " + asset.name + " " + i + " material", mesh, atlas);
            }
        } catch(RuntimeException ex) {
            target.failed = true;
            for(var draw : draws) if(draw != null && draw.mesh != null) draw.mesh.delete();
            if(atlas != null) atlas.delete();
            LOG.error("Kept the original {} on {}", asset.name, target.label, ex);
            return;
        }
        draws[0].ownsTexture = true;
        for(int i = 0; i < parts.length; i++)
            if(draws[i] != null) draws[i].retail = (Obj)drawObject.getAndSet(parts[i], draws[i]);
        LOG.info("HD party | {} | {}{}", asset.name, target.label, target.dart == null ? "" : " | " + target.dart);
    }
}
