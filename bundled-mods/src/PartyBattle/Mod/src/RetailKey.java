package seraphim.party;

import legend.game.tmd.TmdObjTable1c;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Identifies a retail model and its texture by content: geometry, normals, face packets and the TIM. */
record RetailKey(String model, String tim) {
    private static MessageDigest digest() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch(NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }
    private static String sha(byte[] bytes) { return HexFormat.of().formatHex(digest().digest(bytes)); }

    static RetailKey of(TmdObjTable1c[] parts, byte[] tim) {
        var hash = digest();
        var words = ByteBuffer.allocate(16);
        hash.update(words.putInt(parts.length).flip());
        for(var part : parts) {
            hash.update(words.clear().putInt(part.n_vert_04).putInt(part.n_normal_0c)
                .putInt(part.n_primitive_14).putInt(part.scale_18).flip());
            for(var p : part.vert_top_00)
                hash.update(words.clear().putFloat(p.x).putFloat(p.y).putFloat(p.z).flip());
            for(var p : part.normal_top_08)
                hash.update(words.clear().putFloat(p.x).putFloat(p.y).putFloat(p.z).flip());
            for(var group : part.primitives_10) {
                hash.update(words.clear().putInt(group.header()).putInt(group.width()).flip());
                for(var packet : group.data()) hash.update(packet);
            }
        }
        return new RetailKey(HexFormat.of().formatHex(hash.digest()), sha(tim));
    }
}
