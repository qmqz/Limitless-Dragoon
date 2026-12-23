package seraphim.arena;

import legend.core.gpu.Bpp;
import legend.core.gpu.Rect4i;
import legend.core.renderer.*;
import legend.core.renderer.opengl.GlApi;
import legend.game.unpacker.Loader;
import legend.game.combat.Battle;
import legend.game.combat.environment.BattleStage;
import legend.game.modding.events.RenderEvent;
import legend.game.tmd.Tmd;
import legend.game.tmd.TmdObjTable1c;
import legend.game.types.McqHeader;
import org.apache.logging.log4j.LogManager;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;

import java.io.*;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.CRC32;

import static legend.core.GameEngine.*;
import static legend.game.EngineStates.currentEngineState_8004dd04;
import static legend.game.Scus94491BpeSegment.battlePreloadedEntities_1f8003f4;

/** Overrides only the stage draws queued in Battle.tick. The stock TMD tables,
 * MCQ, VRAM and GPU command streams remain available to scripts and effects. */
@Mod(id="seraphim_arenas", version="^3.0.0")
public final class ArenaHD {
    static final org.apache.logging.log4j.Logger LOG = LogManager.getLogger(ArenaHD.class);
    static final boolean PROBE = Boolean.getBoolean("arena.probe");
    private final Path root = Path.of(System.getProperty("arena.textures", "ArenaHD"));
    private final Map<Long,Integer> skies = new HashMap<>();
    private final ArenaShader shader = new ArenaShader();
    private VarHandle batch, queued, mesh;
    private Tmd stage;
    private McqHeader sky;
    private Texture panorama;
    private Obj quad;
    private Surface ground;
    private boolean disabled;

    public ArenaHD() {
        try(var in = new DataInputStream(resource("sky.bin"))) {
            for(int n = in.readInt(); n > 0; n--) skies.putIfAbsent(in.readInt() & 0xffffffffL, in.readInt());
            batch = access(RenderEngine.class,"mainBatch",RenderBatch.class);
            queued = access(QueuedModel.class,"obj",Obj.class);
            mesh = access(TmdObjTable1c.class,"obj",Obj.class);
            EVENTS.register(this);
        } catch(Exception ex) {
            LOG.error("Arena HD unavailable on this engine",ex);
        }
    }

    private static VarHandle access(Class<?> owner, String field, Class<?> type) throws ReflectiveOperationException {
        return MethodHandles.privateLookupIn(owner,MethodHandles.lookup()).findVarHandle(owner,field,type);
    }
    static InputStream resource(String name) throws IOException {
        var in = ArenaHD.class.getResourceAsStream(name);
        if(in == null) throw new FileNotFoundException(name);
        return in;
    }

    private Texture load(String kind, int id, int width, int height) {
        var path = root.resolve(kind).resolve(String.format(Locale.ROOT,"%03d.png",id));
        if(!Files.isRegularFile(path)) {
            LOG.warn("Arena HD missing {}, using retail",path);
            return null;
        }
        // Feather only the last 128 rows of the selected panoramas into
        // the clear color below the MCQ. Keep horizontal wrapping and UVs.
        if(kind.equals("Sky") && (id == 28 || (id >= 71 && id <= 78)) && width == 2560 && height == 3840) {
            int[] w={0}, h={0}, comp={0};
            var pixels=org.lwjgl.stb.STBImage.stbi_load(path.toString(),w,h,comp,4);
            if(pixels != null) try {
                if(w[0]==width && h[0]==height) {
                    int[] clear=switch(id) {
                        case 28 -> new int[]{181,180,156};
                        case 71 -> new int[]{65,12,15};
                        case 72 -> new int[]{24,71,16};
                        case 73 -> new int[]{17,16,84};
                        case 74 -> new int[]{5,3,20};
                        case 75 -> new int[]{65,71,105};
                        case 76 -> new int[]{104,84,21};
                        case 77 -> new int[]{49,19,60};
                        default -> new int[]{82,64,118};
                    };
                    for(int j=0;j<128;j++) {
                        float f=Math.min(1f, j/96f);
                        f=f*f*(3-2*f);
                        for(int i=(height-128+j)*width*4, end=i+width*4;i<end;i+=4)
                            for(int c=0;c<3;c++) {
                                int a=pixels.get(i+c)&255;
                                pixels.put(i+c,(byte)Math.round(a+f*(clear[c]-a)));
                            }
                    }
                    return Texture.create("Arena Sky "+id, b -> {
                        b.data(pixels,width,height); b.minFilter(true); b.magFilter(true);
                        b.wrapS(true); b.wrapT(false);
                    });
                }
            } finally { org.lwjgl.stb.STBImage.stbi_image_free(pixels); }
        }

        Texture texture = Texture.create("Arena " + kind + " " + id, b -> {
            b.png(path);
            b.minFilter(true);
            b.magFilter(true);
            b.wrapS(kind.equals("Sky"));
            b.wrapT(false);
        });
        if(texture.width != width || texture.height != height) {
            LOG.warn("Arena HD invalid dimensions {}x{} for {}, using retail",texture.width,texture.height,path);
            texture.delete();
            return null;
        }
        texture.persistent = true; // Released explicitly when an overlay/stage changes.
        return texture;
    }

    private void clearSky() {
        if(quad != null) quad.delete();
        if(panorama != null) panorama.delete();
        quad = null;
        panorama = null;
        sky = null;
    }

    private void clearStage() {
        if(ground != null) ground.close();
        ground = null;
        stage = null;
    }

    private void bindSky(McqHeader next) {
        clearSky();
        sky = next;
        if(next == null || next.screenWidth_14 <= 16 || next.screenHeight_16 <= 16) return;
        // MCQ and model loads finish independently, sometimes in different frames.
        // Match the actual data instead of binding the next stage's art too early.
        var crc = new CRC32();
        crc.update(next.imageData.getBytes());
        Integer id = skies.get(crc.getValue());
        if(id == null) return;
        try {
            int w = next.screenWidth_14, h = next.screenHeight_16;
            panorama = load("Sky",id,w*10,h*10);
            if(panorama == null) return;
            boolean offset = next.magic_00 == McqHeader.MAGIC_2;
            quad = new QuadBuilder("Arena HD sky " + id)
                .pos(offset ? next.screenOffsetX_28 : 0, offset ? next.screenOffsetY_2a : 0, 0)
                .posSize(w,h).uvSize(1,1).bpp(Bpp.BITS_24).build();
            quad.persistent = true;
            LOG.info("Arena HD sky {} | {}x{}",id,panorama.width,panorama.height);
        } catch(RuntimeException ex) {
            LOG.error("Arena HD retained sky {}",id,ex);
        }
    }

    private void bindStage(Tmd next, BattleStage state) {
        clearStage();
        stage = next;
        if(stage == null || !stage.name.matches("DRGN0/[0-9]{4}/0") || !(RENDERER.api() instanceof GlApi)) return;
        int id = Integer.parseInt(stage.name.substring(6,10)) - 2497;
        if(id < 0 || id > 95) return;
        Texture sheet = null;
        try {
            sheet = load("Surface",id,2048,2048);
            if(sheet == null) return;
            ground = new Surface(sheet,id,state);
            LOG.info("Arena HD surface {} | {} parts, {} scrolling regions, {} scenery patches",id,stage.objTable.length,ground.tracks.size(),ground.patches);
        } catch(IOException | RuntimeException ex) {
            if(sheet != null) sheet.delete();
            LOG.error("Arena HD retained surface {}",id,ex);
        }
    }

    @EventListener public void render(RenderEvent event) {
        if(disabled) return;
        try {
            var loaded = battlePreloadedEntities_1f8003f4;
            if(!(currentEngineState_8004dd04 instanceof Battle) || loaded == null) {
                clearStage(); clearSky();
                return;
            }
            var renderer = (RenderBatch)batch.get(RENDERER);
            if(loaded.skyboxObj != null) {
                if(sky != loaded.stageMcq_9cb0) bindSky(loaded.stageMcq_9cb0);
                if(quad != null) {
                    for(int i = 0; i < renderer.orthoPool.size(); i++) {
                        var entry = renderer.orthoPool.get(i);
                        if(queued.get(entry) == loaded.skyboxObj) {
                            queued.set(entry,quad);
                            entry.texture(panorama);
                        }
                    }
                }
            }
            var state = loaded.stage_963c;
            var next = state.dobj2s_00 == null ? null : state.tmd_5d0;
            if(stage != next) bindStage(next,state);
            if(ground == null || !shader.available()) return;
            // Acquire only meshes that the game has actually created. Never force
            // preparation of an invisible part, or take ownership of an engine mesh.
            for(var part : stage.objTable) {
                var obj = (Obj)mesh.get(part);
                if(obj != null && obj.hasTexture() && !ground.draws.containsKey(obj))
                    ground.draws.put(obj,new Draw(obj,ground,shader));
            }
            boolean active = false;
            for(int i = 0; i < renderer.modelPool.size(); i++) {
                var entry = renderer.modelPool.get(i);
                if(!(entry instanceof QueuedModelBattleTmd)) continue;
                Draw draw = ground.draws.get((Obj)queued.get(entry));
                if(draw == null) continue;
                if(!active) ground.update();
                active = true;
                queued.set(entry,draw);
            }
        } catch(RuntimeException ex) {
            disabled = true;
            clearSky(); clearStage();
            LOG.error("Arena HD disabled after unexpected engine state",ex);
        }
    }

    /** Read the same CPU VRAM snapshot the engine uploaded at frame start.
     * Match complete, cyclically shifted rows, including pauses, reversals,
     * skipped frames and all speed changes. No second animation timer. */
    static final class Track {
        final Rect4i rect;
        final int[] original, live;
        int shift;
        Track(short[] stream, int[] tim) {
            rect = new Rect4i(stream[0],stream[1],stream[2]/4,stream[3]);
            original = new int[rect.w * rect.h];
            live = new int[original.length];
            for(int row = 0; row < rect.h; row++)
                System.arraycopy(tim,(rect.y + row)*64 + rect.x-448,original,row*rect.w,rect.w);
        }
        int locate() {
            GPU.downloadData15(rect,live);
            int start = Math.max(0,shift);
            for(int i = 0; i < rect.h; i++) {
                int row = (start+i)%rect.h, k = row*rect.w;
                if(Arrays.equals(live,0,live.length-k,original,k,original.length) &&
                    Arrays.equals(live,live.length-k,live.length,original,0,k)) return shift = row;
            }
            return shift = -1; // Script replaced this block. Keep the live pixels.
        }
    }

    static final class Surface {
        final int id;
        final IdentityHashMap<Obj, Draw> draws = new IdentityHashMap<>();
        final List<Track> tracks = new ArrayList<>();
        final Texture sheet, reference;
        Texture grass, tree, canopy, sparse, scenery;
        int patches;
        final Texture[] minerals=new Texture[4];
        static final String[] materials={"Karst","Crag","Earth","Bark","Snow","Meadow","Paving","Alloy","Rock026","Flame038"};
        void loadLayers(int[] pixels)throws IOException {
            for(int i=0;i<4;i++) {
                int code=pixels[65532+i];
                if(code==0)continue;
                var tex=minerals[i]=packaged(materials[code-1]);
                tex.use(5+i);
                org.lwjgl.opengl.GL30C.glGenerateMipmap(0x0DE1);
                org.lwjgl.opengl.GL11C.glTexParameteri(0x0DE1,0x2801,0x2703);
                if(org.lwjgl.opengl.GL.getCapabilities().GL_EXT_texture_filter_anisotropic)
                    org.lwjgl.opengl.GL11C.glTexParameterf(0x0DE1,0x84FE,Math.min(8f,org.lwjgl.opengl.GL11C.glGetFloat(0x84FF)));
            }
        }
        int[] regions, tiles, palettes;
        /** Fills in the palette index and colour. Bits 30 and 31 mark those that the art changed (tools/hdpack/strip_arenas.py). */
        static int texel(int kept, int[] words, int i) {
            int index = words[i>>2] >> (i&3)*4 & 15;
            if(i >= 240*256) return kept ^ index;
            if((kept & 1<<30) != 0) index = kept & 15;
            int colour = kept < 0 ? kept>>10 & 0xffff : words[64*240 + (kept>>4 & 63)*16 + index];
            return kept & 0x3c0003f0 | index | colour<<10;
        }
        static Texture packaged(String name)throws IOException {
            try(var stream=resource(name+".png")) {
                byte[] data=stream.readAllBytes();
                var buf=org.lwjgl.system.MemoryUtil.memAlloc(data.length);
                try {
                    buf.put(data).flip();
                    var texture=Texture.create("Arena "+name,b->{
                        b.png(buf);b.wrapS(false);b.wrapT(false);
                        b.minFilter(true);b.magFilter(true);
                    });
                    texture.persistent=true;
                    return texture;
                } finally { org.lwjgl.system.MemoryUtil.memFree(buf); }
            }
        }
        final int[] bounds = new int[40], offsets = new int[10];
        int updates;
        Surface(Texture sheet, int id, BattleStage state) throws IOException {
            this.sheet = sheet;
            this.id = id;
            // The original texture comes from the player's own discs
            var tim = Loader.loadFileSync("SECT/DRGN0.BIN/" + (2497+id) + "/2");
            int[] words = new int[64*256];
            for(int i = 0; i < words.length; i++)
                words[i] = tim.readUShort(i < 64*240 ? 2080 + i*2 : 20 + (i-64*240)*2);
            for(short[] data : state._5f0) {
                if(data == null || data.length < 6 || data[0] == -1) continue;
                var t = new Track(data,words);
                int at = 4*tracks.size();
                bounds[at] = (t.rect.x-448)*4;
                bounds[at+1] = t.rect.y;
                bounds[at+2] = t.rect.w*4;
                bounds[at+3] = t.rect.h;
                tracks.add(t);
            }
            int[] pixels = new int[256*256];
            try(var in = new DataInputStream(new BufferedInputStream(resource("uv/" + id)))) {
                for(int i = 0; i < pixels.length; i++) pixels[i] = texel(in.readInt(),words,i);
            }
            reference = Texture.create("Arena original indices " + id, b -> {
                b.size(256,256);
                b.internalFormat(TextureInternalFormat.R_32_UINT);
                b.dataFormat(TextureDataFormat.RED_INT);
                b.dataType(TextureDataType.UINT);
                b.wrapS(false); b.wrapT(false);
            });
            reference.data(0,0,256,256,TextureDataType.UINT,pixels);
            reference.persistent = true;
            if(id==1) {
                try { grass=packaged("Grass"); tree=packaged("Tree"); canopy=packaged("Canopy"); sparse=packaged("Sparse"); }
                catch(IOException | RuntimeException e) {
                    reference.delete(); releasePlants(); throw e;
                }
            } else {
                try { if(pixels[65531]==0x52DA005) loadLayers(pixels); }
                catch(IOException | RuntimeException ex) {
                    releasePlants(); reference.delete(); throw ex;
                }
                String name = "scenery/" + id;
                try(var stream = ArenaHD.class.getResourceAsStream(name + ".bin")) {
                    if(stream == null) return;
                    var in = new DataInputStream(new BufferedInputStream(stream));
                    int count = in.readInt();
                    if(count < 1 || count > 32) throw new IOException("Invalid scenery count " + count);
                    regions = new int[count*4];
                    tiles = new int[count*4];
                    palettes = new int[count*4];
                    for(int[] block : new int[][] {regions, tiles, palettes})
                        for(int i = 0; i < block.length; i++) block[i] = in.readInt();
                    scenery = packaged(name);
                    patches = count;
                } catch(IOException | RuntimeException e) {
                    LOG.error("Arena HD retained existing surface without scenery {}",id,e);
                }
            }
        }
        void update() {
            for(int i = 0; i < tracks.size(); i++) offsets[i] = tracks.get(i).locate();
            if(PROBE && (++updates == 1 || updates == 25 || updates == 50 || updates % 90 == 0))
                System.out.println("ARENA_TRACK " + id + " " + updates + " " + Arrays.toString(Arrays.copyOf(offsets,tracks.size())));
        }
        void close() {
            for(var draw : draws.values()) draw.delete();
            sheet.delete(); reference.delete();
            if(scenery != null) scenery.delete();
            releasePlants();
        }
        private void releasePlants() {
            for(Texture tex:minerals)if(tex!=null)tex.delete();
            if(canopy!=null)canopy.delete();
            if(sparse!=null)sparse.delete();
            if(grass!=null)grass.delete();
            if(tree!=null)tree.delete();
        }
    }

    static final class Draw extends Obj {
        final Obj original;
        final Surface surface;
        final ArenaShader shader;
        Draw(Obj obj, Surface surface, ArenaShader shader) {
            super("Arena HD " + obj.name);
            this.original = obj;
            this.surface = surface;
            this.shader = shader;
            persistent = true;
        }
        @Override public boolean useBackfaceCulling() { return original.useBackfaceCulling(); }
        @Override public boolean hasTexture() { return original.hasTexture(); }
        @Override public boolean hasTexture(int i) { return original.hasTexture(i); }
        @Override public boolean hasTranslucency() { return original.hasTranslucency(); }
        @Override public boolean hasTranslucency(int i) { return original.hasTranslucency(i); }
        @Override public boolean shouldRender(Translucency t) { return original.shouldRender(t); }
        @Override public boolean shouldRender(Translucency t, int i) { return original.shouldRender(t,i); }
        @Override public int getLayers() { return original.getLayers(); }
        @Override public void render(int layer, int start, int count) {
            int program = shader.bind(surface);
            try { original.render(layer,start,count); } finally { shader.restore(program); }
        }
        @Override public void render(Translucency t, int layer, int start, int count) {
            int program = shader.bind(surface);
            try { original.render(t,layer,start,count); } finally { shader.restore(program); }
        }
        @Override protected void performDelete() {}
    }
}


