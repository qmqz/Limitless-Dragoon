package seraphim.dialogue;

import it.unimi.dsi.fastutil.chars.Char2ObjectMap;
import legend.core.font.Glyph;
import legend.core.gpu.Bpp;
import legend.core.renderer.QuadBuilder;
import legend.game.android.Awt.*;
import java.nio.file.Path;
import static legend.game.android.Awt.RenderingHints.*;
import static seraphim.dialogue.HDDialogue.*;

final class Letterforms {
    // Same type family, cap height and baseline as HDMenus v07. Layout remains
    // measured by the original active font, including script nudge and clipping.
    static final Font FACE=new Font("Franklin Gothic Medium",Font.PLAIN,120);
    static final Font SYMBOL=new Font(Font.DIALOG,Font.PLAIN,120);
    static final FontRenderContext FRC=new FontRenderContext(null,true,true);
    static final double CAP=FACE.createGlyphVector(FRC,"H").getVisualBounds().getHeight();
    static final int SCALE=12,WIDTH=2048,PAD=3,ROW=SCALE*16+PAD*2;
    final Sprite[] tiles;

    Letterforms(Char2ObjectMap<Glyph> glyphs,Path path) {
        boolean smooth=path.endsWith("smooth.json");
        // toArray(IntFunction) is a Java 11 default method: through fastutil's
        // ObjectCollection it isn't desugared and is missing below Android 13.
        var entries=glyphs.values().toArray(new Glyph[0]);
        int[] left=new int[entries.length],top=new int[entries.length];
        tiles=new Sprite[entries.length];
        int x=PAD,y=PAD;
        for(int i=0;i<entries.length;i++){
            int w=entries[i].w*SCALE;
            if(x+w+PAD>WIDTH){x=PAD;y+=ROW;}
            left[i]=x;top[i]=y;x+=w+PAD*2;
        }
        int h=y+ROW;
        var sheet=new BufferedImage(WIDTH,h,BufferedImage.TYPE_INT_ARGB);
        var builder=new QuadBuilder("HD dialogue letters");
        var g=sheet.createGraphics();
        g.setRenderingHint(KEY_ANTIALIASING,VALUE_ANTIALIAS_ON);
        g.setRenderingHint(KEY_STROKE_CONTROL,VALUE_STROKE_PURE);
        g.setRenderingHint(KEY_FRACTIONALMETRICS,VALUE_FRACTIONALMETRICS_ON);
        int count=0;
        boolean[] colourTile=new boolean[entries.length];
        for(int i=0;i<entries.length;i++){
            Glyph m=entries[i];
            int w=m.w*SCALE,t=m.h*SCALE;
            builder.add().bpp(Bpp.BITS_24).pos(m.x,m.y,0).posSize(m.w,m.h)
                .uv(left[i]/(float)WIDTH,top[i]/(float)h).uvSize(w/(float)WIDTH,t/(float)h);
            if(m.chr==' ' || m.h>16 || m.w<=0 || m.h<=0)continue;
            var pen=(Graphics2D)g.create(left[i],top[i],w,t);
            pen.scale(SCALE,SCALE);
            boolean ok=m.colour?letter(pen,m):Prompts.draw(pen,m,smooth);
            pen.dispose();
            if(ok){
                count++;
                colourTile[i]=m.colour;
                tiles[i]=new Sprite(null,null,4*i);
            }
        }
        g.dispose();
        for(int i=0;i<entries.length;i++){
            if(!colourTile[i])continue;
            Glyph m=entries[i];
            int w=m.w*SCALE,t=m.h*SCALE;
            for(int yy=top[i]-1;yy<=top[i]+t;yy++)for(int xx=left[i]-1;xx<=left[i]+w;xx++)
                sheet.setRGB(xx,yy,sheet.getRGB(xx,yy)|0xffffff);
        }
        var obj=builder.build();
        obj.persistent=true;
        var texture=upload("HD dialogue "+path,sheet);
        for(int i=0;i<tiles.length;i++)if(tiles[i]!=null)tiles[i]=new Sprite(obj,texture,4*i);
        System.out.println("HD Dialogue "+path+" "+count+" visible glyphs, "+FACE.getFamily()+", atlas "+WIDTH+" x "+h);
    }

    private static boolean letter(Graphics2D pen,Glyph m) {
        if(m.chr=='1' && m.w==4){
            // The four-unit digit cell is half as wide as 2–9. Keep their
            // stem weight with a short flag and foot instead of squeezing it.
            var p=new Path2D.Double();
            p.moveTo(.26,3.36);p.quadTo(1.41,2.94,1.91,1.85);
            p.lineTo(2.92,1.85);p.lineTo(2.92,9.47);p.lineTo(3.91,9.47);
            p.lineTo(3.91,10.65);p.lineTo(.23,10.65);p.lineTo(.23,9.47);
            p.lineTo(1.43,9.47);p.lineTo(1.43,3.97);p.lineTo(.26,4.59);p.closePath();
            pen.setColor(Color.WHITE);pen.fill(p);
            return true;
        }
        if(m.chr=='□'){
            pen.setStroke(new BasicStroke(1.0f));
            pen.draw(new Rectangle2D.Float(.6f,.6f,m.w-1.2f,m.h-1.2f));
            return true;
        }
        Font font=FACE.canDisplay(m.chr)?FACE:SYMBOL;
        if(!font.canDisplay(m.chr))return false;
        var shape=font.createGlyphVector(FRC,String.valueOf(m.chr)).getOutline();
        var b=shape.getBounds2D();
        if(b.isEmpty())return false;
        final double baseline=10.65;
        double sy=8.8/CAP,sx=Math.min(sy*1.12,(m.w-1.0)/b.getWidth());
        // The engine clips to [1,13) for every script character. Preserve
        // the full accent and tail without scaling the letter horizontally.
        if(b.getMinY()<0)sy=Math.min(sy,(baseline-1.08)/-b.getMinY());
        if(b.getMaxY()>0)sy=Math.min(sy,(12.92-baseline)/b.getMaxY());
        if(sy<=0 || sx<=0)return false;
        pen.translate(m.w*.5+1.0/6-sx*b.getCenterX(),baseline);
        pen.scale(sx,sy);
        pen.setColor(Color.WHITE);
        pen.fill(shape);
        return true;
    }
}
