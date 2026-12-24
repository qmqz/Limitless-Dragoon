package seraphim.additions;

import legend.game.android.Awt.*;

/** UVs in BattleUiParts and BattleHud, expressed in the original pixel grid.
 * All paints use the current draw's 16-entry CLUT. No image enlargement. */
final class HudArt {
    static final int SCALE = 12;
    // Same two local faces as BattleText. No font files distributed.
    private static final Font DISPLAY = new Font("Impact", Font.PLAIN, 128);
    private static final Font FACE = new Font("Franklin Gothic Medium", Font.PLAIN, 128);
    private static final Font NAME = FACE.deriveFont(Font.BOLD);
    private final Color[] p = new Color[16];
    private final Graphics2D g;
    private final BufferedImage img;

    private HudArt(int w,int h,int[] palette){
        for(int i=0;i<16;i++){
            int c=palette[i];
            p[i]=new Color((c&31)*255/31, (c>>5&31)*255/31, (c>>10&31)*255/31, c==0?0:255);
        }
        img=new BufferedImage(w*SCALE,h*SCALE,BufferedImage.TYPE_INT_ARGB);
        g=img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
        g.scale(SCALE,SCALE);
    }

    static BufferedImage render(int u,int v,int du,int dv,int clut,int[] palette,int[] ascii){
        int w=Math.abs(du), h=Math.abs(dv);
        var a=new HudArt(w,h,palette);
        try{
            // Normalize the source rectangle, then apply its original orientation.
            if(du<0){a.g.translate(w,0);a.g.scale(-1,1);u+=du;}
            if(dv<0){a.g.translate(0,h);a.g.scale(1,-1);v+=dv;}
            return a.paint(u,v,w,h,clut,ascii)?a.img:null;
        }finally{a.g.dispose();}
    }

    // standard.fsh interprets alpha as STP on the depth-writing frame,
    // as coverage on digits and centre, and as a pass selector on additive ink.
    static void rgba(BufferedImage image,java.nio.ByteBuffer dst,boolean solid,boolean frame){
        int[] pixels=((DataBufferInt)image.getRaster().getDataBuffer()).getData();
        for(int c:pixels){
            int a=c>>>24,r=c>>16&255,g=c>>8&255,b=c&255;
            if(frame){
                if(a<56){dst.putInt(0);continue;}
                a=a>=199?0:255;
            }else if(!solid){
                r=(r*a+127)/255; g=(g*a+127)/255; b=(b*a+127)/255;
                if(a!=0)a=255;
            }
            dst.put((byte)r).put((byte)g).put((byte)b).put((byte)a);
        }
    }

    private boolean paint(int u,int v,int w,int h,int clut,int[] ascii){
        boolean digit=clut==0x48;
        if(w==8 && h==8 && v==32 && digit && u>=16 && u<=88 && u%8==0){
            int n=(u/8-1)%10; // small atlas runs 1..9,0
            double width=n==1?2.95:4.04;
            letter(""+n,FACE,(5-width)*.5,.22,width,6.64,true);
        }else if(u==72 && v==128 && w==36 && h==16 && digit){
            letter("Miss",DISPLAY,1.45,3.03,33.1,10.0,true);
        }else if(v==40 && w==8 && h==16 && u>=16 && u<=112 && u%8==0){
            int n=u/8-2;
            if(n<=9){
                double width=n==1?4.17:5.87;
                letter(""+n,DISPLAY,(8-width)/2,3.53,width,9.96,digit);
            }else if(n==10)letter("+",FACE,1.08,5.64,5.84,5.85,false);
            else if(n==11)letter("s",DISPLAY,1.98,4.83,4.85,7.16,false);
            else letter("p",DISPLAY,1.57,4.81,5.03,9.05,false);
        }else if(u==120 && v==40 && w==32 && h==16){
            letter("points",DISPLAY,.64,3.51,30.72,10.2,false);
        }else if(clut==0x0a && w==12 && h==12 && u%12==0 && v>=144 && (v-144)%12==0){
            int i=(v-144)/12*21+u/12;
            if(i>=ascii.length || ascii[i]<=0)return false;
            name((char)ascii[i]);
        }else if(clut==0x29 && w==8 && h==16 && (v==64 || v==128)){
            String s=switch(v*256+u){
                case 64*256+232 -> "P"; case 64*256+208 -> "E"; case 64*256+240 -> "!";
                case 128*256+40 -> "R"; case 128*256+48 -> "F"; case 128*256+56 -> "C";
                case 128*256+64 -> "T"; default -> null;
            };
            if(s==null)return false;
            double width=s.equals("!")?2.84:6.12;
            letter(s,DISPLAY,(8-width)/2,5.06,width,9.8,false);
        }else if(clut>=0x50 && clut<=0x57 && ((u==160 && v==192 && w==64 && h==48) ||
                                                (u==200 && v==80 && w==42 && h==8))){
            if(v==80)g.translate(-8,-48);
            frame();
        }else if(clut==0x32 && u==152 && v==208 && w==8 && h==24){
            pointer();
        }else if(clut==0x34 && u==112 && v==200 && w==40 && h==40){
            fill(circle(18,18,18),p[15]);
        }else if(clut>=0x58 && clut<=0x5f && u==224 && v==208 && w==31 && h==31){
            eye();
        }else if(clut>=0x35 && clut<=0x39){
            meter(clut-0x35);
        }else if(clut==0x33 && u==128 && v==64 && w==16 && h==16){
            star();
        }else if(clut==0x12 && u==224 && v==8 && w==15 && h==7){
            fill(poly(2.9,6.98,8.5,.04,14.08,6.98),linear(8,0,8,7,14,8,5,3,8));
            fill(poly(4.45,5.95,8.5,1.34,12.55,5.95),linear(8,1,8,6,8,5,3,1));
        }else if(clut==0xc && u==232 && v==120 && w==23 && (h==23 || h==24)){
            fill(circle(12,13,11.65),radial(12,13,11.65,1,1,3,5,8,10,12,14,15));
        }else if(clut==0x2b && (u==176 || u==183) && (v==64 || v==71)){
            // Count strip has four mirrored corners, four edges and a centre.
            Paint ramp=u==176 && v==64?radial(4.7,4.7,6.42,1,2,3,6,9,13,15,0):
                       u==176?linear(0,0,4,0,14,11,8,5,3):v==64?linear(0,0,0,4,14,11,8,5,3):p[1];
            fill(new Rectangle2D.Double(0,0,w,h),ramp);
        }else return false;
        return true;
    }

    private void name(char c){
        if(c==' ')return;
        double width=switch(c){
            case 'I','i','l' -> 1.85;
            case 'j','r','1' -> 3.75;
            case 't','f' -> 4.35;
            case 'W','m' -> 9.67;
            case 'w','M','Q' -> 8.65;
            case 'E','F','L','J','S' -> 6.05;
            case '\'' -> 2.24;
            default -> Character.isUpperCase(c)?7.38:5.95;
        };
        double top="acemnorpqsuvwxyz".indexOf(c)>=0?3.24:c=='t'?2.04:c=='g'?2.72:c=='-'?5.77:1.15;
        double bottom="gpqyj".indexOf(c)>=0?11.85:c=='Q'?10.94:c=='\''?4.51:c=='-'?7.02:9.91;
        letter(""+c,NAME,Character.isUpperCase(c)?.64:.42,top,width,bottom-top,false);
    }

    // Fit outlines as in BattleText, retaining the floating sprites' dark backing.
    // Additive text uses coloured ink alone so trails never draw black boxes.
    private void letter(String s,Font face,double x,double y,double w,double h,boolean backed){
        var src=face.createGlyphVector(g.getFontRenderContext(),s).getOutline();
        var box=src.getBounds2D();
        var t=AffineTransform.getTranslateInstance(x,y);
        t.scale(w/box.getWidth(),h/box.getHeight());
        t.translate(-box.getX(),-box.getY());
        Shape shape=t.createTransformedShape(src);
        if(backed){
            double r=h<8?.56:1.06;
            var rect=new RoundRectangle2D.Double(x-r,y-r,w+2*r,h+2*r+.33,r,r);
            fill(rect,p[15]);
        }
        fill(shape,linear(x,y,x,y+h,3,1,1,1,3));
    }

    private static Path2D poly(double... xy){
        var path=new Path2D.Double();
        path.moveTo(xy[0],xy[1]);
        for(int i=2;i<xy.length;i+=2)path.lineTo(xy[i],xy[i+1]);
        path.closePath();
        return path;
    }
    private static Ellipse2D circle(double x,double y,double r){
        return new Ellipse2D.Double(x-r,y-r,r*2,r*2);
    }
    private void fill(Shape shape,Paint paint){
        g.setPaint(paint);g.fill(shape);
    }
    private void line(Shape shape,double width,Paint paint){
        g.setPaint(paint);
        g.setStroke(new BasicStroke((float)width,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.draw(shape);
    }
    private Color[] colours(int... indices){
        Color[] colors=new Color[indices.length];
        for(int i=0;i<indices.length;i++)colors[i]=p[indices[i]];
        return colors;
    }
    private static float[] stops(int n){
        float[] f=new float[n];
        for(int i=0;i<n;i++)f[i]=i/(n-1f);
        return f;
    }
    private Paint linear(double x,double y,double u,double v,int... ix){
        return new LinearGradientPaint((float)x,(float)y,(float)u,(float)v,stops(ix.length),colours(ix));
    }
    private Paint radial(double x,double y,double r,int... ix){
        return new RadialGradientPaint((float)x,(float)y,(float)r,stops(ix.length),colours(ix));
    }

    // The bottom quad is a crop of this same drawing at (8,48). Ellipses
    // continue through that boundary. The original plain index-15 backing
    // stays behind the separately queued centre, pupil and flash.
    private void frame(){
        var base=new Path2D.Double();
        base.moveTo(3.5,1.55);
        base.curveTo(6.4,.86,9.5,8.4,9.95,13.2);
        base.lineTo(10.67,20.48);base.lineTo(12.2,21.54);
        base.lineTo(15.12,12.94);base.quadTo(15.6,11.5,17.1,12.84);
        base.lineTo(19.3,15.3);base.quadTo(24.72,10.52,31.4,9.66);
        base.lineTo(31.82,5.9);base.quadTo(31.94,4.4,33.72,4.4);
        base.lineTo(38.12,4.4);base.quadTo(39.41,4.54,40.31,8.84);
        base.lineTo(42.17,9.37);base.quadTo(44.95,5.9,46.83,9.34);
        base.lineTo(48.07,12.02);base.quadTo(57.04,17.77,59.09,27.96);
        base.lineTo(63.39,30.19);base.quadTo(64.37,31.71,62.79,32.14);
        base.lineTo(57.26,32.62);base.quadTo(56.58,39.64,50.86,45.46);
        base.lineTo(52.32,47.08);base.lineTo(49.52,47.71);
        base.lineTo(49.46,49.52);base.lineTo(45.82,49.72);
        base.quadTo(42.7,53.43,36.52,53.57);
        base.lineTo(34.58,52.84);base.lineTo(33.5,53.49);
        base.quadTo(16.21,51.71,12.68,37.07);
        base.lineTo(9.7,33.04);base.lineTo(4.86,27.64);base.quadTo(3.56,25.81,3.63,23.34);
        base.lineTo(4.52,14.47);base.closePath();
        fill(base,linear(33,4,27,54,7,4,10,10,13,7));
        line(base,1.12,p[14]);
        // Flared left wing. Each ridge follows the change of section at the heel.
        var wing=new Path2D.Double();
        wing.moveTo(4.38,1.97);wing.quadTo(9.14,5.4,9.52,16.36);
        wing.lineTo(10.16,21.97);wing.quadTo(11.6,23.14,15.42,24.24);
        wing.lineTo(15.26,39.3);wing.lineTo(12.43,33.99);wing.lineTo(6.11,26.93);
        wing.quadTo(4.89,25.6,5.21,22.41);wing.quadTo(6.15,11.87,4.38,1.97);
        fill(wing,linear(4.5,15,11.7,14.4,13,10,6,2,5,10,13));
        fill(poly(7.73,20.46,9.9,22.27,15.94,24.56,15.07,35.19,13.16,29.85,7.6,24.36),
             linear(13,30,16.2,25.71,10,5,2,1,3,7));
        var chine=new Path2D.Double();
        chine.moveTo(5.12,3.36);chine.curveTo(8.72,9,7.07,19.37,8.3,23.48);
        chine.curveTo(9.32,26.03,13.58,27.04,14.58,32.24);
        line(chine,.52,linear(6,4,13,30,7,4,1,1,4));
        // Bevel around the eye, shaded along opposing arcs.
        var shell=new Ellipse2D.Double(13.69,10.46,42.59,42.24);
        fill(shell,linear(28,10,42,53,2,5,10,13,4));
        line(new Arc2D.Double(14.63,11.39,40.82,40.82,93,84,Arc2D.OPEN),1.12,
             linear(15,24,34,10,10,5,1,2));
        line(new Arc2D.Double(14.63,11.39,40.82,40.82,190,73,Arc2D.OPEN),1.43,
             linear(15,39,32,53,5,2,4,10,1));
        line(new Arc2D.Double(14.63,11.39,40.82,40.82,272,73,Arc2D.OPEN),1.33,
             linear(36,52,55,37,1,7,10,13));
        // Top socket, the two swept spurs and the beveled right tooth.
        fill(poly(31.34,11.76,32.6,5.59,34.86,5.09,35.04,12.11),linear(32,5,34,12,10,7,4,2));
        fill(poly(35.76,5.02,38.51,5.6,40.23,9.86,42.75,12.72,36.29,12.03),
             linear(36,9,41.83,7.41,2,4,7,10));
        line(new Line2D.Double(35.47,4.82,35.47,12.3),.83,p[14]);
        fill(poly(14.09,17.97,15.75,12.78,22.47,19.16,18.99,21.24),linear(15,19,18.42,15.81,10,4,1,7,13,2));
        fill(poly(15.7,12.94,21.6,18.5,20.04,19.21),p[2]);
        fill(poly(40.28,13.09,44.02,8.11,46.02,8.9,47.69,12.88,59.11,28.34,54.12,28.92,50.24,20.01),
             linear(44,9,58,28,4,2,7,7,4,7));
        fill(poly(41.49,13.39,46.35,9.51,45.24,12.29,56.39,22.83,45.32,14.14),
             linear(43,12,55,22,1,6,10));
        fill(poly(54.3,27.88,57.2,27.84,62.94,30.76,56.53,32.35,54.62,33.9),
             linear(57,27.92,57,32.4,2,1,4,7,13));
        fill(poly(45.72,49.42,49.45,44.68,49.3,49.23),linear(47,47,49,49,10,5,10));
        line(new Line2D.Double(34.62,51.17,34.62,53.08),1.24,p[14]);
        fill(circle(35,32,19.47),p[15]);
        line(circle(35,32,19.43),.55,linear(30,12,40,51,10,14,13));
        line(circle(35,32,17.36),1.43,linear(17,32,53,32,9,11,8,11,9));
        line(circle(35,32,16.77),.46,p[12]);
    }

    private void pointer(){
        fill(poly(0,0,7,0,7,4.4,5.58,5.3,4.47,8.72,2.46,8.72,1.51,5.3,0,4.4),p[8]);
        fill(poly(1,1,6,1,6,3.92,4.69,4.22,3.89,7.95,3.09,7.95,2.29,4.22,1,3.92),
             linear(3,1,3,7,2,3,4,5,6));
        fill(poly(3.5,8.33,5.03,10.94,5.03,21.97,3.5,24,1.97,21.97,1.97,10.94),p[8]);
        fill(poly(3.5,9.14,4.81,11.2,4.81,21.9,3.5,23.47,2.19,21.9,2.19,11.2),
             linear(2.86,17,4.14,17,7,3,3,7));
    }

    private Paint glint(double x,double y,double radius,int... indices){
        var c=colours(indices);
        c[4]=new Color(c[4].getRGB()&0xffffff,true);
        return new RadialGradientPaint((float)x,(float)y,(float)radius,new float[]{0,.25f,.4f,.58f,1},c);
    }

    private void eye(){
        // Separate passes for dark eye and flash use the same registered art.
        var lens=new Path2D.Double();
        lens.moveTo(16.4,1.23);
        lens.curveTo(24,1.23,30.85,7.81,30.85,15.47);
        lens.curveTo(30.85,24.08,23.98,30.92,16.31,30.92);
        lens.curveTo(8.16,30.92,1.48,24.38,1.48,16.11);
        lens.curveTo(1.48,8.36,8.15,1.23,16.4,1.23);
        fill(lens,radial(15.19,12.7,16.21,1,3,5,6,9,11,13,14));
        Shape clip=g.getClip();g.clip(lens);
        g.setComposite(AlphaComposite.SrcOver.derive(.94f));
        // Fade toward the *same hue* at zero coverage. A transparent
        // black stop here would create a dark circle in the highlight.
        fill(circle(11.69,11.55,6.95),glint(11.69,11.55,6.95,0,0,0,1,3));
        var save=g.getTransform();
        g.translate(16.45,28.66);g.scale(1,.68);
        fill(circle(0,0,10),glint(0,0,10,3,4,6,9,11));
        g.setTransform(save);
        var slit=new Path2D.Double();
        slit.moveTo(16.27,5.04);slit.curveTo(14.78,12.65,14.29,21.28,16.49,26.14);
        slit.curveTo(18.15,21.11,17.78,11.4,16.27,5.04);
        fill(slit,linear(16,5,16,26,6,9,11,13,14,14,8));
        g.setComposite(AlphaComposite.SrcOver);g.setClip(clip);
    }

    private void meter(int i){
        // Fitted to the five *independent* atlas pieces in SEffe. Brightness
        // and placement still belong to the original queued meter draws.
        double[][] arc={{-14,0,33.46,6.2,.7,44.88},{-11,-17,33.33,6,45.27,65.94},
                        {-3,-24,32.85,5.94,66.3,79.76},{0,-28,32.28,5.6,80.37,88.12},
                        {4,-28,32.1,5.36,88.78,96.94}};
        int[] ink={11,11,8,8,5}, shoulder={12,8,4,7,11};
        double[] a=arc[i];
        var path=new Arc2D.Double(a[0]-a[2],a[1]-a[2],2*a[2],2*a[2],-a[4],a[4]-a[5],Arc2D.OPEN);
        for(int n=0;n<3;n++){
            g.setStroke(new BasicStroke((float)(a[3]+1.38-n*1.43),BasicStroke.CAP_BUTT,BasicStroke.JOIN_ROUND));
            g.setColor(p[n==0?2:n==1?shoulder[i]:ink[i]]);
            g.draw(path);
        }
    }

    private void star(){
        fill(circle(8,8,7.74),radial(8,8,7.74,1,2,4,7,10,12,14,15));
        g.rotate(Math.PI/4,8,8);
        for(int j=0;j<2;j++){
            fill(poly(-1.27,8,8,6.7,17.27,8,8,9.3),linear(-1.27,8,17.27,8,14,8,2,1,2,8,14));
            g.rotate(Math.PI/2,8,8);
        }
    }
}
