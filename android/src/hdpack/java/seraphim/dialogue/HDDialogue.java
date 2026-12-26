package seraphim.dialogue;

import it.unimi.dsi.fastutil.chars.Char2ObjectMap;
import legend.core.font.Font;
import legend.core.font.Glyph;
import legend.game.Menus;
import legend.game.android.AndroidEnv;
import legend.game.inventory.WhichMenu;
import legend.core.renderer.*;
import legend.game.Text;
import legend.game.modding.events.RenderEvent;
import org.joml.Matrix4f;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;
import org.lwjgl.system.MemoryUtil;
import legend.game.android.Awt.BufferedImage;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.IdentityHashMap;
import java.util.Map;
import static legend.core.GameEngine.*;

@Mod(id="hd_dialogue",version="^3.0.0")
public final class HDDialogue {
    static final String MENU_FACE="seraphim.hdmenus.Lettering";
    private static Field field(Class<?> owner,String name) throws ReflectiveOperationException {
        Field f=owner.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }
    private static Field mesh, start, matrix, glyphs, fontMesh, batch;
    private static Obj[] borders, arrows;
    private static boolean inside, failed;
    private static Font active, stock;
    private static final Map<Font,Letterforms> faces=new IdentityHashMap<>();
    private static final Map<Obj,Sprite> frames=new IdentityHashMap<>();

    public HDDialogue() {
        try {
            mesh=field(QueuedModel.class,"obj");
            start=field(QueuedModel.class,"startVertex");
            matrix=field(QueuedModel.class,"transforms");
            glyphs=field(Font.class,"glyphs");
            fontMesh=field(Font.class,"obj");
            batch=field(RenderEngine.class,"mainBatch");
            borders=(Obj[])field(Text.class,"textboxBorderObjs").get(null);
            arrows=(Obj[])field(Text.class,"textboxArrowObjs").get(null);
            EVENTS.register(this);
        } catch(ReflectiveOperationException | RuntimeException ex) {
            fail(ex);
        }
    }
    private static void fail(Exception ex) {
        failed=true;
        System.err.println("HD Dialogue: retaining original draws. "+ex);
    }

    // The game queues script dialogue after RenderEvent. Chain at the existing
    // callback, leaving temporary engine callbacks (movies, Dabas) untouched.
    @EventListener public void frame(RenderEvent event) {
        if(failed)return;
        // renderTextboxText calls queueChar directly. On a fast boot the
        // first script line can precede every renderText call that normally
        // initializes the font. Font.init is idempotent and must run here on
        // the render thread, even when the after-game hook is already active.
        try {prepareFont();}
        catch(ReflectiveOperationException | RuntimeException ex){fail(ex);return;}
        if(inside)return;
        class AfterGame implements Runnable {
            Runnable previous;
            @Override public void run() {
                inside=true;
                try {previous.run();}
                finally {inside=false;}
                if(!failed)try {finish();}catch(ReflectiveOperationException | RuntimeException ex){fail(ex);}
            }
        }
        var hook=new AfterGame();
        hook.previous=RENDERER.setRenderCallback(hook);
    }

    private static Font unwrap(Font f) throws ReflectiveOperationException {
        if(f==null || f.path==null || !(f.path.equals(Path.of("gfx/fonts/smooth.json")) ||
                                       f.path.equals(Path.of("gfx/fonts/default.json"))))return null;
        if(f.getClass().getName().equals(MENU_FACE))f=(Font)field(f.getClass(),"original").get(f);
        return f.getClass()==Font.class?f:null;
    }

    private static void prepareFont() throws ReflectiveOperationException {
        if(active!=DEFAULT_FONT) {
            active=DEFAULT_FONT;
            stock=unwrap(active);
        }
        if(stock!=null)stock.init();
    }

    @SuppressWarnings("unchecked")
    private static void finish() throws ReflectiveOperationException {
        // HDMenus already keeps the original menus on low-memory devices.
        // Don't build a second dialogue atlas for their first menu text.
        if(Menus.whichMenu_800bdc38!=WhichMenu.NONE_0 && AndroidEnv.isLowRam())return;
        if(active!=DEFAULT_FONT)prepareFont();
        if(borders[0]!=null && !frames.containsKey(borders[0])) {
            frames.clear();
            Trim.populate(frames,borders,arrows);
        }
        Obj font=stock==null?null:(Obj)fontMesh.get(stock);
        var queue=((RenderBatch)batch.get(RENDERER)).orthoPool;
        for(int i=0,n=queue.size();i<n;i++){
            if(!(queue.get(i) instanceof QueuedModelStandard q))continue;
            Obj obj=(Obj)mesh.get(q);
            if(obj==font && font!=null){
                Letterforms face=faces.get(stock);
                if(face==null){
                    face=new Letterforms((Char2ObjectMap<Glyph>)glyphs.get(stock),stock.path);
                    faces.put(stock,face);
                }
                int first=start.getInt(q);
                if(first<0 || first/4>=face.tiles.length)continue;
                var glyph=face.tiles[first/4];
                if(glyph==null)continue;
                // Core HUD labels have three offset passes. Textbox dialogue
                // submits one clipped shadow immediately before its own ink.
                Matrix4f m=(Matrix4f)matrix.get(q);
                int pass=Math.round(m.m32()*10)%40;
                if(pass>=1&&pass<=3){
                    m.m30(m.m30()-(pass&1)*.77f*m.m00());
                    m.m31(m.m31()-(pass>>1)*.77f*m.m11());
                } else if(q.modelScissor().w>0 && i+1<n){
                    var next=queue.get(i+1);
                    if(mesh.get(next)==obj && start.getInt(next)==first){
                        Matrix4f v=(Matrix4f)matrix.get(next);
                        if(m.m32()==v.m32()+4 && m.m30()==v.m30()+1 && m.m31()==v.m31()+1){
                            m.m30(m.m30()-.57f);
                            m.m31(m.m31()-.57f);
                        }
                    }
                }
                glyph.draw(q);
            } else {
                var s=frames.get(obj);
                if(s!=null)s.draw(q);
            }
        }
    }
    record Sprite(Obj obj,Texture texture,int start) {
        void draw(QueuedModelStandard q) throws IllegalAccessException {
            mesh.set(q,obj);
            q.vertices(start,4).texture(texture).useTextureAlpha().translucency(Translucency.HALF_B_PLUS_HALF_F);
        }
    }

    static Texture upload(String name,BufferedImage image) {
        int w=image.getWidth(),h=image.getHeight();
        var b=MemoryUtil.memAlloc(w*h*4);
        try {
            for(int y=0;y<h;y++)for(int x=0;x<w;x++){
                int c=image.getRGB(x,y);
                b.put((byte)(c>>>16)).put((byte)(c>>>8)).put((byte)c).put((byte)(c>>>24));
            }
            b.flip();
            Texture t=Texture.create(name,builder->{
                builder.data(b,w,h);
                builder.minFilter(true);builder.magFilter(true);
                builder.wrapS(false);builder.wrapT(false);
            });
            t.persistent=true;
            return t;
        } finally {MemoryUtil.memFree(b);}
    }
}
