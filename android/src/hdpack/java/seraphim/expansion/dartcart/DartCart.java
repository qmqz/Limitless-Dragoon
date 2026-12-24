package seraphim.expansion.dartcart;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import legend.core.GameEngine;
import legend.core.renderer.TextureBuilder;
import legend.game.modding.events.submap.SubmapLoadEvent;
import legend.game.submap.RetailSubmap;
import legend.game.tim.Tim;
import legend.game.tmd.TmdObjTable1c;
import legend.game.tmd.TmdObjTable1c.Primitive;
import legend.game.tmd.UvAdjustmentMetrics14;
import org.apache.logging.log4j.LogManager;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import seraphim.pixel.Art.Access;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.function.Consumer;
import java.util.zip.CRC32;

import static legend.game.DrgnFiles.drgnBinIndex_800bc058;

/** Reuse FieldProps' standalone minecart art for the four retained CART parts. */
@Mod(id="dart_cart", version="^3.0.0")
public final class DartCart {
    private Access originals;
    private Access bindings;
    private byte[] atlas;

    public DartCart() {
        try (var in = DartCart.class.getResourceAsStream("D151.png")) {
            if (in == null) throw new IOException("Missing D151.png");
            atlas = in.readAllBytes();
            originals = new Access(RetailSubmap.class, "pxls", List.class);
            bindings = new Access(RetailSubmap.class, "sobjTextureOverrides", Int2ObjectMap.class);
        } catch (IOException | ReflectiveOperationException | RuntimeException e) {
            LogManager.getLogger(DartCart.class).error("Dart cart disabled", e);
            return;
        }
        GameEngine.EVENTS.register(this);
    }

    static int slot(int disc, int cut) {
        if (disc != 1 && disc != 2) return -1;
        return switch (cut) {
            case 158 -> 3;
            case 163, 164, 165, 166 -> 0;
            default -> -1;
        };
    }

    static boolean matches(TmdObjTable1c[] parts, Tim tim) {
        if (parts.length != 19 || tim == null || tim.getImageRect().h != 112 ||
            tim.getImageRect().w * tim.getBpp().widthDivisor != 64) return false;
        var checksum = new CRC32();
        checksum.update(tim.getData().getBytes());
        if (checksum.getValue() != 363823196L) return false;
        checksum.reset();
        for (var part : parts) for (var group : part.primitives_10) {
            if ((group.header() & 0x04000000) == 0) continue;
            int count = (group.header() & 0x08000000) == 0 ? 3 : 4;
            for (var data : group.data()) for (int i = 0; i < count; i++)
                checksum.update(data, 4*i, 2);
        }
        return checksum.getValue() == 1906854176L;
    }

    static final class CartPage extends UvAdjustmentMetrics14 {
        private final IdentityHashMap<Primitive, Integer> cart = new IdentityHashMap<>();

        CartPage(UvAdjustmentMetrics14 retail, TmdObjTable1c[] parts) {
            super(retail.index, retail.clutX, retail.clutY, retail.tpageX, retail.tpageY);
            for (int i = 15; i <= 18; i++)
                for (var group : parts[i].primitives_10) cart.put(group, i);
        }

        @Override public void apply(Primitive group) {
            Integer part = cart.get(group);
            if (part == null) {
                super.apply(group);
                return;
            }
            int count = (group.header() & 0x08000000) == 0 ? 3 : 4;
            for (var data : group.data()) {
                if ((data[7] & 1) != 0 && (data[6] & 0x80) != 0) continue; // Already 24 bpp
                // Wheel, chassis, lower planks. Keep upper panels and all U values.
                int shift = part == 17 ? ((data[1] & 255) >= 80 ? 48 : 0) : part == 16 ? 64 : 56;
                for (int i = 0; i < count; i++) data[4*i+1] -= (byte)shift;
            }
            PNG.apply(group);
        }
    }

    @EventListener
    @SuppressWarnings("unchecked")
    public void bind(SubmapLoadEvent event) {
        if (!(event.getSubmap() instanceof RetailSubmap map)) return;
        int disc = drgnBinIndex_800bc058;
        int slot = slot(disc, map.cut);
        if (slot < 0 || slot >= map.objects.size() || slot >= map.uvAdjustments.size()) return;
        // The legacy Seles-only mod has the same ID, so check the live class too.
        if (GameEngine.MODS.getLoadedMods().stream().noneMatch(m -> "seles_dart_model".equals(m.modId) &&
            m.mod != null && "seraphim.dart.GlobalDart".equals(m.mod.getClass().getName()))) return;
        var tims = (List<Tim>) originals.get(map);
        var overrides = (Int2ObjectMap<Consumer<TextureBuilder>>) bindings.get(map);
        var obj = map.objects.get(slot);
        var uv = map.uvAdjustments.get(slot);
        if (slot >= tims.size() || uv.index == 0 || overrides.containsKey(slot) || obj.model == null ||
            obj.animations.isEmpty() || obj.animations.getFirst() == null ||
            obj.animations.getFirst().modelPartCount_0c != 19) return;
        var parts = obj.model.tmdPtr_00.tmd.objTable;
        if (!matches(parts, tims.get(slot))) return;
        // These ten routes have no shared model aliases.
        for (int i = 0; i < map.objects.size(); i++)
            if (i != slot && map.objects.get(i).model == obj.model) return;
        map.uvAdjustments.set(slot, new CartPage(uv, parts));
        overrides.put(slot, this::upload);
        LogManager.getLogger(DartCart.class).info("Dart cart D151 | disc {} cut {} slot {}", disc, map.cut, slot);
    }

    private void upload(TextureBuilder builder) {
        var data = MemoryUtil.memAlloc(atlas.length);
        try {
            builder.png(data.put(atlas).flip());
            builder.minFilter(true);
            builder.magFilter(true);
            builder.wrapS(false);
            builder.wrapT(false);
        } finally { MemoryUtil.memFree(data); }
    }
}
