package seraphim.dialogue;

import legend.core.font.Glyph;
import legend.game.android.Awt.*;
import static seraphim.dialogue.Letterforms.*;

final class Prompts {
    private static final Color DARK=new Color(0x2a2a2a),MID=new Color(0x404040),RIM=new Color(0x5b5b5b),WHITE=Color.WHITE;
    private static final int[] FACE_LED={0x16d65d,0xff3b3b,0x068bff,0xffc400};
    private static final int[] SHAPE_LED={0x8888ff,0xff8f8f,0xd28bc6,0x09dc88};

    private static void label(Graphics2D g,String s,int w,int h,double x,double y){
        var shape=FACE.deriveFont(Font.BOLD).createGlyphVector(FRC,s).getOutline();
        var b=shape.getBounds2D();
        var t=AffineTransform.getTranslateInstance(x,y);
        t.scale(w/b.getWidth(),h/b.getHeight());
        t.translate(-b.getCenterX(),-b.getCenterY());
        g.fill(t.createTransformedShape(shape));
    }
    private static void circle(Graphics2D g,Color c,int r){
        g.setColor(c);g.fillOval(50-r,50-r,r*2,r*2);
    }
    private static void cap(Graphics2D g,boolean stick){
        circle(g,DARK,49);circle(g,stick?MID:RIM,43);circle(g,stick?RIM:MID,36);
        g.setColor(WHITE);
    }
    private static void chevron(Graphics2D g,int x,int y,int angle){
        var old=g.getTransform();g.translate(x,y);g.rotate(angle*Math.PI/2);
        g.setStroke(new BasicStroke(6f,BasicStroke.CAP_SQUARE,BasicStroke.JOIN_MITER));
        g.drawPolyline(new int[]{-9,0,9},new int[]{5,-4,5},3);
        g.setTransform(old);
    }
    private static void ps(Graphics2D g,int i,boolean smooth) {
        if(smooth)cap(g,false);
        g.setStroke(new BasicStroke(smooth?5.5f:12f,BasicStroke.CAP_SQUARE,BasicStroke.JOIN_MITER));
        g.setColor(smooth?new Color(SHAPE_LED[i]):WHITE);
        var save=g.getTransform();
        if(!smooth){g.translate(-29,-29);g.scale(1.58,1.58);}
        switch(i){
            case 0->{ g.drawLine(30,30,70,70);g.drawLine(70,30,30,70); }
            case 1->g.drawOval(26,26,48,48);
            case 2->g.drawRect(30,30,40,40);
            case 3->g.drawPolygon(new int[]{29,50,71},new int[]{69,27,69},3);
        }
        g.setTransform(save);
    }
    static boolean draw(Graphics2D g,Glyph m,boolean smooth){
        int k=m.chr-0xe000;
        int h=smooth?m.h:Math.min(10,m.w+2);
        g.translate(0,smooth?0:6.8-h*.5);g.scale(m.w*.01,h*.01);
        g.setColor(WHITE);
        if(k>=0x200&&k<=0x203){ps(g,k-0x200,smooth);return true;}
        if(k>=12&&k<=15){
            if(smooth){cap(g,false);g.setColor(new Color(FACE_LED[k-12]));}
            label(g,"ABXY".substring(k-12,k-11),smooth?36:78,smooth?43:87,50,49);
            return true;
        }
        if(k>=0&&k<=3){
            int angle=new int[]{0,2,3,1}[k];
            g.rotate(Math.PI/2*angle,50,50);
            if(!smooth){
                g.setStroke(new BasicStroke(10));g.drawPolygon(new int[]{14,50,86},new int[]{72,28,72},3);
            } else {
                for(int i=0;i<4;i++){
                    g.setColor(DARK);g.fillRoundRect(29,1,42,53,12,12);
                    g.rotate(Math.PI/2,50,50);
                }
                for(int i=0;i<4;i++){
                    g.setColor(MID);g.fillRoundRect(34,5,32,56,6,6);
                    g.rotate(Math.PI/2,50,50);
                }
                g.setColor(WHITE);g.fillRoundRect(34,5,32,33,6,6);
            }
            return true;
        }
        if(k==4||k==5||k==0x100){
            if(smooth){g.scale(1.0,1.02);cap(g,false);}
            if(k==4&&!smooth)label(g,"SEL",92,77,50,50);
            else if(k==0x100&&!smooth)label(g,"SEL",93,74,50,50);
            else if(k==5&&!smooth){
                g.setStroke(new BasicStroke(10f));
                g.drawPolygon(new int[]{11,11,90},new int[]{28,72,50},3);
            }
            else{
                if(k==5)g.rotate(Math.PI,50,50);
                g.fillPolygon(new int[]{28,65,65},new int[]{50,28,72},3);
            }
            return true;
        }
        if(k==0x101 || k==0x102){
            if(smooth)cap(g,false);
            else {g.translate(-25,-25);g.scale(1.5,1.5);}
            if(k==0x101){for(int y=31;y<=63;y+=16)g.fillRect(25,y,50,6);}
            else{
                g.setStroke(new BasicStroke(6));g.drawRect(40,40,31,29);
                g.drawPolyline(new int[]{33,27,27,57,57},new int[]{55,55,27,27,33},5);
            }
            return true;
        }
        if(k==6||k==9||k==7||k==10){
            boolean trigger=k==7||k==10,left=k<9;
            if(!smooth){label(g,(left?"L":"R")+(trigger?"T":"B"),90,77,50,50);return true;}
            g.setColor(DARK);g.fillRoundRect(1,1,98,98,16,16);
            g.setColor(MID);g.fillRoundRect(6,5,88,89,13,13);
            g.setColor(RIM);g.fillRoundRect(9,trigger?54:9,82,trigger?39:80,10,10);
            g.setColor(WHITE);label(g,(left?"L":"R")+(trigger?"T":"B"),trigger?57:39,trigger?25:36,50,trigger?30:50);
            return true;
        }
        if(k==8||k==11||k>=16&&k<=19){
            boolean left=k==8||k==16||k==17;
            String side=left?"L":"R";
            if(smooth){
                cap(g,true);
                if(k>=16){
                    boolean vertical=(k&1)==1;
                    chevron(g,vertical?50:17,vertical?17:50,vertical?0:3);
                    chevron(g,vertical?50:83,vertical?83:50,vertical?2:1);
                    label(g,side+"S",vertical?50:41,vertical?25:23,50,50);
                } else label(g,side+"S",48,26,50,50);
            } else if(k<16){
                g.setStroke(new BasicStroke(8));g.drawOval(8,8,84,84);
                label(g,side,40,55,50,50);
            } else {
                label(g,side,32,82,20,50);
                boolean vertical=(k&1)==1;
                chevron(g,vertical?68:49,vertical?20:50,vertical?0:3);
                chevron(g,vertical?68:89,vertical?80:50,vertical?2:1);
            }
            return true;
        }
        return false;
    }
}
