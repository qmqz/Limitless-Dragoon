package seraphim.party;

import legend.game.tmd.TmdObjTable1c;
import java.util.zip.CRC32;

/** Dart's retail models have 15 to 19 parts. Maps each channel to a part of the battle model, or -1 for a scene prop. */
enum DartLayout {
    STANDARD, SWORD, EXTRA_2, EXTRA_11, CART;

    private static final int WORLD_MAP = 0x8a5a7613;
    /** Right hand holding the sword. The battle model file stores it after the 15 body parts. */
    private static final int SWORD_HAND = 15;

    int source(int channel) {
        if(this == SWORD && channel == 6) return SWORD_HAND;
        if(this == CART && channel >= 15) return -1;
        int insert = this == EXTRA_2 ? 2 : this == EXTRA_11 ? 11 : 99;
        return channel < insert ? channel : channel == insert ? -1 : channel - 1;
    }

    static boolean isWorldMap(TmdObjTable1c[] parts) { return signature(parts) == WORLD_MAP; }

    static DartLayout identify(TmdObjTable1c[] parts) {
        int n = parts.length;
        if(n != 15 && n != 16 && n != 19) return null;
        return switch(signature(parts)) {
            case 0xf42a2b9b, WORLD_MAP, 0x78891c49, 0xdbea214b,
                 0xf5159790, 0x1e8ab198, 0x87de292a, 0xcda68b03 -> n == 15 ? STANDARD : null;
            case 0x84618ddd, 0x1297de5d, 0x45c81299 -> n == 15 ? SWORD : null;
            case 0xc6c01f3c -> n == 16 ? EXTRA_2 : null;
            case 0xe5bca180 -> n == 16 ? EXTRA_11 : null;
            case 0x871ec9cc -> n == 19 ? CART : null;
            default -> null;
        };
    }

    /** Positions only. Other mods and the engine may already have changed the texture coordinates. */
    private static int signature(TmdObjTable1c[] parts) {
        var crc = new CRC32();
        for(var part : parts) {
            integer(crc, part.n_vert_04); integer(crc, part.n_normal_0c);
            integer(crc, part.n_primitive_14); integer(crc, part.scale_18);
            for(var p : part.vert_top_00) {
                word(crc, (int)p.x); word(crc, (int)p.y); word(crc, (int)p.z);
            }
        }
        return (int)crc.getValue();
    }
    private static void word(CRC32 crc, int v) { crc.update(v); crc.update(v >>> 8); }
    private static void integer(CRC32 crc, int v) { word(crc, v); word(crc, v >>> 16); }
}
