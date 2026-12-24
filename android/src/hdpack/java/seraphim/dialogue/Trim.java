package seraphim.dialogue;

import legend.core.gpu.Bpp;
import legend.core.renderer.Obj;
import legend.core.renderer.QuadBuilder;
import legend.game.android.Awt.BufferedImage;
import java.util.Map;
import static legend.core.GameEngine.GPU;
import static seraphim.dialogue.HDDialogue.*;

/** Reconstruct the thin metal section and the animated gem from the game's
 * own two palettes and light profiles. All eight joins and all seven poses
 * remain individual draws at the coordinates supplied by Text. */
final class Trim {
    private static final int S=16, CEL=16*S;
    private static final int[] U={0,48,0,48,16,0,48,16}, V={0,0,32,32,0,16,16,32};
    // Only 1/5 and 2/4 are exact matches. 6 shares 0's silhouette but a
    // different facet and bar intensity, so it keeps a separate tile.
    private static final int[] ORDER={0,1,2,3,2,1,4}, SOURCE={0,1,2,3,6};

    static void populate(Map<Obj,Sprite> out,Obj[] borders,Obj[] arrows){
        if(arrows[6]==null || borders[7]==null)return;
        // Wait for the UI TIM upload. Respect a mod supplying another theme.
        if((GPU.getPixel15(833,484)&0xffff)!=0x4afa || (GPU.getPixel15(1009,484)&0xffff)!=0x1803)return;
        int[][] rail=source(832,0,64,48),glass=source(1008,64,112,14);
        if(rail[0][0]==0 || glass[0][0]==0)return;
        var img=new BufferedImage(4*CEL,4*CEL,BufferedImage.TYPE_INT_ARGB);
        var builder=new QuadBuilder("HD dialogue trims");
        for(int j=0;j<8+SOURCE.length;j++){
            boolean arrow=j>=8;
            int left=j%4*CEL,top=j/4*CEL,h=arrow?14:16;
            for(int y=0;y<h*S;y++)for(int x=0;x<CEL;x++){
                double xx=(x+.5)/S,yy=(y+.5)/S;
                int c=arrow?pointer(glass,SOURCE[j-8],xx,yy):bevel(rail,j,xx,yy);
                img.setRGB(left+x,top+y,c);
            }
            builder.add().bpp(Bpp.BITS_24).pos(arrow?-8:0,arrow?-6:0,0).posSize(16,h)
                .uv(left/(float)img.getWidth(),top/(float)img.getHeight())
                .uvSize(CEL/(float)img.getWidth(),h*S/(float)img.getHeight());
        }
        var obj=builder.build();obj.persistent=true;
        var texture=upload("HD dialogue frame and cursor",img);
        for(int j=0;j<8;j++)out.put(borders[j],new Sprite(obj,texture,4*j));
        for(int j=0;j<7;j++)out.put(arrows[j],new Sprite(obj,texture,4*(8+ORDER[j])));
        System.out.println("HD Dialogue frame 8 slices, 7 cursor frames");
    }

    private static int[][] source(int cx,int start,int width,int height) {
        int[] p=new int[16];
        for(int i=0;i<16;i++) {
            int c=GPU.getPixel15(cx+i,484);
            p[i]=((c&31)*255/31)<<16 | ((c>>5&31)*255/31)<<8 | (c>>10&31)*255/31;
        }
        int[][] rgb=new int[height][width];
        for(int y=0;y<height;y++)for(int x=0;x<width;x++){
            int u=start+x;
            rgb[y][x]=p[GPU.getPixel15(896+u/4,256+y)>>(4*(u&3))&15];
        }
        return rgb;
    }
    private static double s(double a) {
        a=Math.clamp(a,0,1);return a*a*(3-2*a);
    }
    private static int mix(int a,int b,double t){
        return (int)Math.round((a>>16&255)*(1-t)+(b>>16&255)*t)<<16 |
               (int)Math.round((a>>8&255)*(1-t)+(b>>8&255)*t)<<8 |
               (int)Math.round((a&255)*(1-t)+(b&255)*t);
    }
    private static int light(int c,double factor){
        return Math.min(255,(int)((c>>16&255)*factor))<<16 |
               Math.min(255,(int)((c>>8&255)*factor))<<8 |
               Math.min(255,(int)((c&255)*factor));
    }
    private static int band(int[][] map,boolean horizontal,int a,double b){
        b=Math.clamp(b-.5,0,horizontal?62.99:44.99);
        int k=(int)b;
        return horizontal?mix(map[a][k],map[a][k+1],s(b-k)):mix(map[k][a],map[k+1][a],s(b-k));
    }
    private static int bevel(int[][] map,int j,double x,double y){
        x+=U[j];y+=V[j];
        boolean right=j==1||j==3||j==6,bottom=j==2||j==3||j==7;
        double dx=j==4||j==7?99:right?64-x:x,dy=j==5||j==6?99:bottom?46-y:y;
        boolean horizontal=dy<dx;
        double d=Math.min(dx,dy);
        if(d<0||d>3)return 0;
        int outer=horizontal?(bottom?45:0):(right?63:0),dir=outer==0?1:-1;
        double along=horizontal?x:y;
        // Both rails overlap the corner quads slightly in the original. Join
        // on an equal light level at each end even when the box stretches.
        if(j==4||j==7){
            if(x<18)along=13.33+(x-16)*2.335;
            if(x>30)along=30+(x-30)*10.33;
        }
        if(j==5||j==6){
            if(y<18)along=12+(y-16)*3;
            if(y>30)along=30+(y-30)*3;
        }
        along=Math.max(along,3.5);
        along=Math.min(along,horizontal?60.5:42.5);
        int a=band(map,horizontal,outer,along);
        int b=band(map,horizontal,outer+dir,along);
        int c=band(map,horizontal,outer+dir*2,along);
        double brightness=1;
        if(d<.8)brightness=.72+.41*s(d/.39)-.15*s((d-.39)/.41);
        int shade=mix(a,b,s((d-.65)/.85));
        if(d>1.65)shade=mix(shade,c,s((d-1.65)/.88));
        brightness*=1-.22*s((d-2.46)/.54);
        if(j<4)brightness*=1-.14*(1-s(Math.abs(dx-dy)/.23));
        return 0xff000000|light(shade,brightness);
    }
    private static int gemSample(int[][] map,int source,int pose,double x,double y){
        x=Math.clamp(x-.5,0,14.999);y=Math.clamp(y-.5,pose+1,10);
        int i=(int)x,j=(int)y,k=i+source*16;
        double tx=s(x-i);
        int a=mix(map[j][k],map[j][k+1],tx);
        int b=mix(map[j+1][k],map[j+1][k+1],tx);
        return mix(a,b,s(y-j));
    }
    private static int pointer(int[][] map,int source,double x,double y){
        int frame=Math.min(source,6-source);
        int rim=map[0][0];
        // The red wedge descends through three intermediate poses. Its lower
        // reflective bar is stationary as the highlight travels leftward.
        double d=Math.min(y-frame,Math.min(7.95-Math.abs(x-8),(.67*(12.9+frame-y)-Math.abs(x-8))*.83));
        double base=Math.min(8-Math.abs(x-8),1.5-Math.abs(y-12.5));
        if(d<-.12 && base<-.12)return 0;
        int shade=rim;
        if(d>0){
            int facet=gemSample(map,source,frame,x,y);
            double ridge=8.0+(1.5-frame)*(.45+.075*(y-frame));
            double spec=1-s(Math.abs(x-ridge)/.42);
            int stone=light(facet,(x<ridge?1.04:.93)+.16*spec);
            if(y<frame+1.5)stone=mix(stone,0xffcfbf,.20*(1-s((y-frame-1.16)/.32)));
            shade=mix(rim,stone,s((d-.7)/.4));
        }
        if(base>0) {
            double k=Math.clamp(x-.5,0,14.99);
            int i=(int)k;
            int bar=mix(map[12][source*16+i],map[12][source*16+i+1],s(k-i));
            shade=mix(shade,light(bar,1+.09*(12.5-y)),s((base-.76)/.35));
        }
        int alpha=(int)Math.round(255*s((Math.max(d,base)+.085)/.17));
        return alpha<<24|shade;
    }
}
