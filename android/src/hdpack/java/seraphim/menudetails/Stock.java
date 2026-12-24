package seraphim.menudetails;

import legend.game.android.Awt.BufferedImage;
import legend.game.android.Awt.ImageIO;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;

final class Stock {
    static final String[] RETAIL={"dart","lavitz","shana","rose","haschel","albert","meru","kongol","miranda"};
    static final String PORTRAITS="seraphim/hdmenus/portraits/";
    static final String TITLE="TitleBackground-4K-v01.jar", MENU="HDMenus-v09.jar";
    static final Map<String,String> FACES=new HashMap<>();
    static final Map<String,String> ORIGINALS=new HashMap<>();

    static void init() throws IOException {
        for(String line:read("Portraits.csv")){
            if(line.isBlank()||line.startsWith("sha256"))continue;
            String[] values=line.split(",");
            FACES.put(values[0],values[1]);
        }
        for(String line:read("originals.txt")){
            if(line.isBlank())continue;
            String[] values=line.split(" ",2);
            ORIGINALS.put(values[1],values[0]);
        }
    }
    static List<String> read(String name)throws IOException{
        try(var in=resource(name)){
            return new String(in.readAllBytes(),StandardCharsets.UTF_8).replace("\ufeff","").lines().toList();
        }
    }
    static InputStream resource(String name)throws IOException{
        var in=Stock.class.getResourceAsStream(name);
        if(in==null)throw new FileNotFoundException(name);
        return in;
    }
    static byte[] fromMod(Path mods,String archive,String name)throws IOException{
        if(TITLE.equals(archive)){
            try(var in=seraphim.pixel.Art.open(seraphim.title.TitleBackground.class,"TitleBackground","title.png")){
                if(in!=null)return in.readAllBytes();
            }
        }
        try(var in=Stock.class.getResourceAsStream("/"+name)){
            if(in!=null)return in.readAllBytes();
        }
        throw new FileNotFoundException(name);
    }
    static String hash(byte[] rgba) {
        try{
            byte[] digest=MessageDigest.getInstance("SHA-256").digest(rgba);
            var out=new StringBuilder(digest.length*2);
            for(byte b:digest){
                out.append(Character.forDigit((b>>>4)&15,16));
                out.append(Character.forDigit(b&15,16));
            }
            return out.toString();
        }
        catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
    }
    static boolean original(Path base,String name){
        try{return hash(Files.readAllBytes(base.resolve(name))).equals(ORIGINALS.get(name));}
        catch(IOException ex){return false;}
    }
    // Match exact RGBA bytes at each saved rect. Neither save slots, character
    // IDs, names nor atlas offsets identify a stock portrait.
    static String face(BufferedImage atlas,int x,int y,int w,int h) {
        if(w!=48 || h!=48 || x<0 || y<0 || x>atlas.getWidth()-48 || y>atlas.getHeight()-48)return null;
        var bytes=new byte[48*48*4];
        int pos=0;
        for(int row=0;row<48;row++)for(int col=0;col<48;col++){
            int pixel=atlas.getRGB(x+col,y+row);
            bytes[pos++]=(byte)(pixel>>>16);
            bytes[pos++]=(byte)(pixel>>>8);
            bytes[pos++]=(byte)pixel;
            bytes[pos++]=(byte)(pixel>>>24);
        }
        return FACES.get(hash(bytes));
    }
    static BufferedImage decode(byte[] bytes,int w,int h)throws IOException{
        var img=ImageIO.read(new ByteArrayInputStream(bytes));
        if(img==null||img.getWidth()!=w||img.getHeight()!=h)throw new IOException("Unexpected atlas dimensions");
        return img;
    }
}