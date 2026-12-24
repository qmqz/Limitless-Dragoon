package seraphim.battletext;

import legend.core.gpu.Bpp;
import legend.core.renderer.*;
import legend.game.combat.Battle;
import legend.game.combat.ui.BattleHud;
import legend.game.modding.events.RenderEvent;
import legend.game.types.BattleUiParts;
import legend.game.types.UiType;
import org.joml.Vector2f;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;
import org.lwjgl.system.MemoryUtil;

import legend.game.android.Awt.*;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import static legend.core.GameEngine.*;
import static legend.game.EngineStates.currentEngineState_8004dd04;
import static legend.game.Menus.uiFile_800bdc3c;
import static legend.game.Scus94491BpeSegment.battleUiParts;
import static legend.core.renderer.Translucency.HALF_B_PLUS_HALF_F;

/** Typography for the dedicated combat sprite sheets. All layout and animation
 *  remain on the game's queued draws. The stock font and VRAM are read-only. */
@Mod(id="battle_text",version="^3.0.0")
public final class BattleText {
    private Field obj, first, clut, blend, batch, statusMesh, partsMesh, levelBase, buttonBase;
    private boolean inside, stopped;
    private final Map<Stamp,Texture> type=new HashMap<>();
    private final Map<Integer,Obj> rects=new HashMap<>();
    private final Map<Integer,Integer> reportIds=new HashMap<>();
    private UiType report;
    private static final boolean CHECK=Boolean.getBoolean("battle.proof");
    private static final int[] REPORT={3,4,5,6,7,8,9,10,11,12,34,59,60,61,62,63,64,71};

    private static Field field(Class<?> c,String name) throws ReflectiveOperationException {
        Field f=c.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }
    public BattleText(){
        try {
            batch=field(RenderEngine.class,"mainBatch");
            obj=field(QueuedModel.class,"obj");
            first=field(QueuedModel.class,"startVertex");
            clut=field(QueuedModel.class,"clutOverride");
            blend=field(QueuedModelStandard.class,"translucency");
            statusMesh=field(BattleHud.class,"floatingTextType1Digits");
            partsMesh=field(BattleUiParts.class,"obj");
            levelBase=field(BattleUiParts.class,"levelUpVert");
            buttonBase=field(BattleUiParts.class,"buttonVert");
            EVENTS.register(this);
        } catch(ReflectiveOperationException | RuntimeException e){fallback(e);}
    }
    private void fallback(Exception e) {
        stopped=true;
        System.err.println("BattleText: keeping stock sprites. "+e);
    }
    // Menus and script 832 draw after RenderEvent. Chain only the active
    // gameplay callback, including any other mod's wrapper in either order.
    @EventListener public void frame(RenderEvent ev) {
        if(inside || stopped || !(currentEngineState_8004dd04 instanceof Battle))return;
        class Late implements Runnable {
            Runnable previous;
            public void run(){
                inside=true;
                try {previous.run();} finally {inside=false;}
                if(!stopped && currentEngineState_8004dd04 instanceof Battle b)
                    try {finish(b);}catch(ReflectiveOperationException | RuntimeException e){fallback(e);}
            }
        }
        Late late=new Late();
        late.previous=RENDERER.setRenderCallback(late);
    }

    private void finish(Battle b)throws ReflectiveOperationException {
        var queue=((RenderBatch)batch.get(RENDERER)).orthoPool;
        Object status=statusMesh.get(b.hud), parts=partsMesh.get(battleUiParts);
        int level=levelBase.getInt(battleUiParts), button=buttonBase.getInt(battleUiParts);
        var ui=uiFile_800bdc3c==null?null:uiFile_800bdc3c._d2d8();
        if(report!=ui){
            report=ui;
            reportIds.clear();
            if(report!=null)for(int id:REPORT){
                if(id>=report.entries_08.length)continue;
                var m=report.entries_08[id].metrics_00();
                if(m.length==1 && m[0].height_0a==8 && m[0].width_08==reportWidth(id))
                    reportIds.put(m[0].vertexStart,id);
            }
        }
        for(int i=0,n=queue.size();i<n;i++){
            if(!(queue.get(i) instanceof QueuedModelStandard q))continue;
            Object mesh=obj.get(q);
            if(mesh==null)continue;
            int v=first.getInt(q);
            if(mesh==status && v>=0 && v<40){
                stamp(q,Kind.STATUS,v/4,8,8,896,304,false);
            } else if(report!=null && mesh==report.obj){
                Integer id=reportIds.get(v);
                if(id==null)continue;
                Vector2f p=(Vector2f)clut.get(q);
                if(p.x==736 && p.y==497)stamp(q,Kind.REPORT,id,reportWidth(id),8,736,497,false);
            } else if(mesh==parts){
                Vector2f p=(Vector2f)clut.get(q);
                if(v>=level && v<level+32){
                    stamp(q,Kind.LEVEL,(v-level)/4,7,16,(int)p.x,(int)p.y,true);
                } else if(v>=button){
                    int id=(v-button)/4;
                    // Unused index 23 is a strip of unrelated atlas letters.
                    // AdditionFX owns the separate dial callbacks and damage.
                    if((id>=3 && id<=13) || id==17){
                        stamp(q,Kind.BUTTON,id,id==17?40:id==13?16:8,16,(int)p.x,(int)p.y,true);
                    }
                }
            }
        }
    }
    private static int reportWidth(int id){
        return switch(id){case 59->16; case 60,61,62->24; case 64->32; default->8;};
    }

    private enum Kind {STATUS, REPORT, LEVEL, BUTTON}
    private record Stamp(Kind kind, int id, int w, int h, int ink){}

    private void stamp(QueuedModelStandard q,Kind kind,int id,int w,int h,int cx,int cy,boolean liveBlend)throws IllegalAccessException{
        // Palette row changes during LEVEL UP! and on its two flash frames.
        int ink=GPU.getPixel15(cx+1,cy)&0xffff;
        if((ink&0x7fff)==0)return;
        var s=new Stamp(kind,id,w,h,ink);
        Texture image=type.computeIfAbsent(s,BattleText::make);
        int rw=kind==Kind.REPORT?1:w, rh=kind==Kind.REPORT?1:h;
        Obj quad=rects.computeIfAbsent(rw*256+rh,key->{
            Obj o=new QuadBuilder("BattleText "+rw+"x"+rh).bpp(Bpp.BITS_24)
                    .posSize(rw,rh).uvSize(1,1).build();
            o.persistent=true;
            return o;
        });
        obj.set(q,quad);
        q.vertices(0,4).texture(image).useTextureAlpha();
        // Apply half intensity only to STP ink when that mode is requested.
        // The native shader premultiplies the antialias edge on additive draws.
        Translucency mode=liveBlend && (ink&0x8000)!=0 ? (Translucency)blend.get(q):null;
        if(mode==null)q.translucency(HALF_B_PLUS_HALF_F).alpha(1);
        else q.alpha(mode==HALF_B_PLUS_HALF_F?.5f:1);
    }

    private static final Font FACE=new Font("Franklin Gothic Medium",Font.PLAIN,128);
    private static final Font DISPLAY=new Font("Impact",Font.PLAIN,128);
    private static final int SCALE=16;
    private static Texture make(Stamp s){
        if(CHECK)System.out.println("BATTLE_TEXT "+s);
        int w=s.w*SCALE,h=s.h*SCALE;
        BufferedImage img=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=img.createGraphics();
        g.scale(SCALE,SCALE);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
        var ink=new Color((s.ink&31)*255/31,((s.ink>>5)&31)*255/31,((s.ink>>10)&31)*255/31);
        int id=s.id;
        switch(s.kind){
            case STATUS -> digit(g,id,5,ink);
            case REPORT -> {
                switch(id){
                    case 34->letter(g,"/",FACE,.7,.42,4.75,6.94,ink);
                    case 59->letter(g,"LV",FACE,.94,.38,8.9,6.66,ink);
                    case 60->{
                        // Same draw, scissored to its first 8 units for D'EXP.
                        letter(g,"D'",FACE,.7,.38,6.7,6.66,ink);
                        letter(g,"LV",FACE,10.08,.38,10.8,6.66,ink);
                    }
                    case 61->letter(g,"EXP.",FACE,.88,.38,18.4,6.66,ink);
                    case 62->letter(g,"GOLD",FACE,.88,.38,21.63,6.66,ink);
                    case 63->letter(g,"G",FACE,.5,.38,5.7,6.66,ink);
                    case 64->letter(g,"ITEMS",FACE,.88,.38,25.3,6.66,ink);
                    case 71->letter(g,"–",FACE,.37,3.12,3.68,.93,ink);
                    default->digit(g,id-3,6,ink);
                }
            }
            case LEVEL -> {
                String a="LEVELUP!".substring(id,id+1);
                double width=id==7?2.9:5.6;
                letter(g,a,DISPLAY,(7-width)/2,5.06,width,9.8,ink);
            }
            case BUTTON -> {
                if(id==17)letter(g,"Miss",DISPLAY,2.3,2.45,31.55,9.78,ink);
                else if(id==13)letter(g,"%",FACE,1.3,1.6,11.5,11,ink);
                else {
                    double width=id==4?4.17:5.87;
                    letter(g,String.valueOf(id-3),DISPLAY,(8-width)/2,2.38,width,9.96,ink);
                }
            }
        }
        g.dispose();
        var pixels=MemoryUtil.memAlloc(w*h*4);
        try {
            for(int c:img.getRGB(0,0,w,h,null,0,w))pixels.put((byte)(c>>16)).put((byte)(c>>8)).put((byte)c).put((byte)(c>>>24));
            pixels.flip();
            Texture tex=Texture.create("BattleText "+s,b->{
                b.data(pixels,w,h);
                b.magFilter(true);b.minFilter(true);
                b.wrapS(false);b.wrapT(false);
            });
            tex.persistent=true;
            return tex;
        } finally {MemoryUtil.memFree(pixels);}
    }
    private static void digit(Graphics2D g,int n,int advance,Color c){
        double w=advance-(n==1?1.85:.93);
        letter(g,Integer.toString(n),FACE,(advance-w)/2,.39,w,6.62,c);
    }
    private static void letter(Graphics2D g,String text,Font font,double x,double y,double w,double h,Color ink){
        var src=font.createGlyphVector(g.getFontRenderContext(),text).getOutline();
        var box=src.getBounds2D();
        var t=AffineTransform.getTranslateInstance(x,y);
        t.scale(w/box.getWidth(),h/box.getHeight());
        t.translate(-box.getX(),-box.getY());
        var shape=t.createTransformedShape(src);
        g.setColor(new Color(7,9,16,222));
        g.setStroke(new BasicStroke(.62f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.translate(.24,.35);
        g.draw(shape);g.fill(shape);
        g.translate(-.24,-.35);
        g.draw(shape);
        var edge=new Color(ink.getRed()*82/100,ink.getGreen()*82/100,ink.getBlue()*82/100);
        g.setPaint(new GradientPaint(0,(float)(y+h*.47),ink,0,(float)(y+h),edge));
        g.fill(shape);
    }
}
