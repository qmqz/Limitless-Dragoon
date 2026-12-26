package seraphim.pixel;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;
import legend.core.renderer.*;
import legend.game.modding.events.submap.SubmapEnvironmentTextureEvent.ForegroundRegion;
import java.io.*;
import java.lang.reflect.Field;
import java.nio.*;
import java.nio.file.*;
import java.util.zip.*;
/** Reads the HD pack from shared storage. The pack can be full size or the half-size
 *  one from tools/hdpack. Anything missing leaves the original art in place. */
public final class Art {
    /** True for the authored size and for the half-size pack, where odd sizes round up. */
    public static boolean fits(Texture t,int w,int h) {
        return t.width==w && t.height==h || t.width==(w+1)/2 && t.height==(h+1)/2;
    }
    public static final Path ROOT = legend.game.android.AndroidEnv.hdPackDir().toPath();
    static { Log.i("Dragoon4K", "Texture folder "+ROOT+" accessible="+Files.isDirectory(ROOT)); }
    // Only data entries are read. Never put external archives on the class path.
    public static InputStream open(Class<?> owner,String pack,String key) {
        if(!key.endsWith(".png")) return owner.getResourceAsStream(key);
        String path=key.startsWith("/") ? key.substring(1) : owner.getPackage().getName().replace('.','/')+"/"+key;
        try(ZipFile zip=new ZipFile(ROOT.resolve("Packs/"+pack+".zip").toFile())){
            ZipEntry e=zip.getEntry(path);
            if(e==null || e.getSize()<1 || e.getSize()>128L*1024*1024) throw new IOException(path);
            try(InputStream in=zip.getInputStream(e)){
                byte[] raw=new byte[(int)e.getSize()];
                new DataInputStream(in).readFully(raw);
                return new ByteArrayInputStream(raw){
                    public byte[] readAllBytes(){if(pos!=0)return super.readAllBytes();pos=count;return buf;}
                };
            }
        }catch(IOException | RuntimeException ex){Log.w("Dragoon4K","Missing "+pack+"/"+path,ex);return null;}
    }
    // Android's normal bitmap decode premultiplies alpha. Preserve straight RGBA for cutouts.
    private static ByteBuffer staging;
    public static void pixels(TextureBuilder b, ByteBuffer source){pixels(b,source,null);}
    /** With a colour, the bottom thirtieth of the image fades into it. */
    public static void pixels(TextureBuilder b, ByteBuffer source, int[] fade){
        pixels(b,source,fade,null);
    }
    private static void pixels(TextureBuilder b, ByteBuffer source, int[] fade, int[] cutout){
        byte[] bytes;
        if(source.hasArray() && source.arrayOffset()==0 && source.remaining()==source.array().length) bytes=source.array();
        else {bytes=new byte[source.remaining()];source.get(bytes);}
        BitmapFactory.Options o=new BitmapFactory.Options();
        o.inScaled=false; o.inPremultiplied=false; o.inPreferredConfig=Bitmap.Config.ARGB_8888;
        o.inJustDecodeBounds=true;
        BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);
        int w=o.outWidth,h=o.outHeight;
        if(w<1||h<1||w>16384||h>16384||(long)w*h>33554432) throw new IllegalArgumentException("Invalid dimensions "+w+"x"+h);
        o.inJustDecodeBounds=false;
        Bitmap bmp=BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);
        if(bmp==null)throw new IllegalArgumentException("Invalid artwork");
        try{
            if(bmp.getConfig()!=Bitmap.Config.ARGB_8888 || bmp.getRowBytes()!=w*4)throw new IllegalArgumentException("Unexpected bitmap layout");
            int size=w*h*4;
            // Environment loads and builder callbacks run synchronously on the renderer.
            if(staging==null || staging.capacity()<size)staging=ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder());
            staging.clear();bmp.copyPixelsToBuffer(staging);staging.flip();
            int rows=fade==null?0:h/30;
            for(int j=0;j<rows;j++){
                float f=Math.min(1f,j/(rows*.75f));
                f=f*f*(3-2*f);
                for(int i=(h-rows+j)*w*4,end=i+w*4;i<end;i+=4)for(int c=0;c<3;c++){
                    int a=staging.get(i+c)&255;
                    staging.put(i+c,(byte)Math.round(a+f*(fade[c]-a)));
                }
            }
            if(cutout==null) {
                b.data(staging,w,h);
            } else {
                Cutout.compact(staging,w,h,cutout);
                b.data(staging,cutout[4],cutout[5]);
            }
        }finally{bmp.recycle();}
    }
    /** Replaces the bound texture, which has to be the last one loaded, by its brightness as the arena shader weighs it.
     *  Phones are limited by how much they read, and this is a quarter. Tiling fades the last 11% into the start,
     *  which the shader otherwise does with up to four reads per lookup. */
    public static void brightness(int w,int h,boolean tile){
        byte[] row=new byte[w*4], grey=new byte[w*h];
        staging.clear();
        for(int y=0;y<h;y++){
            staging.get(row);
            for(int x=0;x<w;x++)grey[y*w+x]=(byte)((64*(row[x*4]&255)+154*(row[x*4+1]&255)+38*(row[x*4+2]&255)+128)>>8);
        }
        int tw=tile?Math.round(w*.89f):w, th=tile?Math.round(h*.89f):h;
        // The RGBA upload and conversion are complete. Reuse its larger direct buffer for R8.
        ByteBuffer out=staging;
        out.clear();
        if(tile){
            for(int y=0;y<h;y++)for(int x=0;x<w-tw;x++)grey[y*w+x]=fade(grey[y*w+x+tw],grey[y*w+x],x+.5f,w-tw);
            for(int y=0;y<h-th;y++)for(int x=0;x<tw;x++)grey[y*w+x]=fade(grey[(y+th)*w+x],grey[y*w+x],y+.5f,h-th);
        }
        for(int y=0;y<th;y++)out.put(grey,y*w,tw);
        out.flip();
        legend.game.android.ModGl.glTexBrightness(tw,th,out,tile);
    }
    private static byte fade(byte from,byte to,float at,float length){
        float f=at/length;
        f=f*f*(3-2*f);
        return (byte)Math.round((from&255)*(1-f)+(to&255)*f);
    }
    public static Texture png(String name, ByteBuffer src){
        return Texture.create(name,b->pixels(b,src));
    }
    /** Background at index zero, then full-canvas foregrounds in slot order. */
    public static Texture layer(String name, byte[] png, int index, ForegroundRegion[] regions, int w, int h) throws IOException {
        int[] rect=index==0 ? null : new int[6];
        Texture t=Texture.create(name,b->pixels(b,ByteBuffer.wrap(png),null,rect));
        int cw=rect==null?t.width:rect[2], ch=rect==null?t.height:rect[3];
        if(!(cw==w && ch==h || cw==(w+1)/2 && ch==(h+1)/2)){
            t.delete();
            throw new IOException("Unexpected canvas for "+name);
        }
        if(rect!=null && (cw!=t.width || ch!=t.height)){
            regions[index-1]=new ForegroundRegion(t,rect[0],rect[1],cw,ch);
        }
        return t;
    }
    public static final class Access {
        private final Field f;
        public Access(Class<?> c,String n,Class<?> t)throws ReflectiveOperationException{
            f=c.getDeclaredField(n);
            if(f.getType()!=t) throw new NoSuchFieldException(n);
            f.setAccessible(true);
        }
        public Object get(){return get(null);}
        public Object get(Object o){try{return f.get(o);}catch(IllegalAccessException ex){throw new IllegalStateException(ex);}}
        public Object getAndSet(Object o,Object v){Object old=get(o);set(o,v);return old;}
        public void set(Object v){set(null,v);}
        public void set(Object o,Object v){try{f.set(o,v);}catch(IllegalAccessException ex){throw new IllegalStateException(ex);}}
    }
    public static boolean accessible(Field f){f.setAccessible(true);return true;}
}

