package seraphim.party;

import legend.core.renderer.MeshObj;
import legend.core.renderer.Obj;
import legend.core.renderer.Texture;
import legend.core.renderer.Translucency;

/** One body part. Draws the battle mesh with its own texture, or the retail mesh while the option is off. */
final class Draw extends Obj {
    /** Null when the battle model has nothing on this channel */
    final MeshObj mesh;
    private final Texture texture;
    Obj retail;
    /** One part per model frees the shared atlas */
    boolean ownsTexture;

    Draw(String name, MeshObj mesh, Texture texture) {
        super(name);
        this.mesh = mesh;
        this.texture = texture;
    }

    private Obj shown() { return HDParty.enabled ? mesh : retail; }

    @Override public boolean useBackfaceCulling() { var o = shown(); return o == null || o.useBackfaceCulling(); }
    @Override public boolean hasTexture() { var o = shown(); return o != null && o.hasTexture(); }
    @Override public boolean hasTexture(int i) { var o = shown(); return o != null && o.hasTexture(i); }
    @Override public boolean hasTranslucency() { var o = shown(); return o != null && o.hasTranslucency(); }
    @Override public boolean hasTranslucency(int i) { var o = shown(); return o != null && o.hasTranslucency(i); }
    @Override public boolean shouldRender(Translucency t) { var o = shown(); return o != null && o.shouldRender(t); }
    @Override public boolean shouldRender(Translucency t, int i) { var o = shown(); return o != null && o.shouldRender(t, i); }
    @Override public int getLayers() { var o = shown(); return o == null ? 0 : o.getLayers(); }

    @Override public void render(int layer, int start, int count) {
        var o = shown();
        if(o == null) return;
        if(o == mesh) texture.use(0);
        o.render(layer, start, count);
    }

    @Override public void render(Translucency t, int layer, int start, int count) {
        var o = shown();
        if(o == null) return;
        if(o == mesh) texture.use(0);
        o.render(t, layer, start, count);
    }

    @Override public void delete() {
        super.delete();
        if(mesh != null) mesh.delete();
        if(retail != null) retail.delete();
        if(ownsTexture) texture.delete();
    }

    @Override protected void performDelete() {}
}
