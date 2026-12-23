package seraphim.hdmenus;

import java.awt.*;
import java.awt.font.FontRenderContext;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;

/** Every glyph has the same scale. Only the space around it is rounded to the engine's whole-unit advances. */
final class TypeFace {
    private static final Font FACE=new Font("Franklin Gothic Medium",Font.PLAIN,120);
    private static final FontRenderContext FRC=new FontRenderContext(null,true,true);
    private static final double CAP=FACE.createGlyphVector(FRC,"H").getVisualBounds().getHeight();
    private static final int SCALE=12;
    /** Cap height and baseline in menu units */
    private static final double HEIGHT=8.8,BASE=10.65;
    /** Slightly condensed, so text takes up no more room than in the original font */
    private static final double CONDENSE=.93;
    /** Extra room around the cell for overhangs, and below it for descenders */
    static final int PAD=1,DROP=3;
    private static double natural(char c) {
        return FACE.createGlyphVector(FRC,String.valueOf(c)).getGlyphMetrics(0).getAdvance()*HEIGHT/CAP*CONDENSE;
    }
    /** 0 if the face doesn't draw this character */
    static int advance(char c) {
        return c<33 || c>126 || !FACE.canDisplay(c)?0:Math.max(2,(int)Math.round(natural(c)));
    }
    static BufferedImage glyph(char c,int width,int height) {
        if(advance(c)==0)return null;
        var shape=FACE.createGlyphVector(FRC,String.valueOf(c)).getOutline();
        if(shape.getBounds2D().isEmpty())return null;
        double sy=HEIGHT*SCALE/CAP;
        var image=new BufferedImage((width+2*PAD)*SCALE,height*SCALE,BufferedImage.TYPE_INT_ARGB);
        var g=image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.translate((PAD+(width-natural(c))*.5)*SCALE,BASE*SCALE);
        g.scale(sy*CONDENSE,sy);
        g.setColor(Color.WHITE);
        g.fill(shape);
        g.dispose();
        int[] pixels=((DataBufferInt)image.getRaster().getDataBuffer()).getData();
        for(int i=0;i<pixels.length;i++)pixels[i]|=0xffffff;
        return image;
    }
}
