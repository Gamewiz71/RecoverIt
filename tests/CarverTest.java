package com.recoverit.app;
import java.io.*;
import java.util.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
public class CarverTest {
    static int checks;
    static void check(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
    static byte[] image(String format)throws Exception {BufferedImage im=new BufferedImage(20,16,BufferedImage.TYPE_INT_RGB);for(int x=0;x<20;x++)for(int y=0;y<16;y++)im.setRGB(x,y,(x*1234567)^(y*7654321));ByteArrayOutputStream b=new ByteArrayOutputStream();check(ImageIO.write(im,format,b),"fixture writer");return b.toByteArray();}
    static byte[] join(byte[]...a)throws Exception{ByteArrayOutputStream b=new ByteArrayOutputStream();for(byte[] x:a)b.write(x);return b.toByteArray();}
    static Carver.Result scan(byte[] b)throws Exception{return Carver.scan(new ByteArrayInputStream(b),b.length+1,100,()->false);}
    public static void main(String[]args)throws Exception{
        byte[] jpg=image("jpeg"),png=image("png"),webp=Base64.getDecoder().decode("UklGRjgAAABXRUJQVlA4ICwAAACQAQCdASoKAAkAAUAmJaACdLoAA5gA/vBsr/9g7/84D/5wH9MH9H5lyc5wAA==");
        byte[] padding=new byte[65535];Arrays.fill(padding,(byte)42);byte[] all=join(padding,jpg,new byte[]{1,2,3},png,webp,new byte[]{2,3});
        Carver.Result r=scan(all);check(r.hits.size()==3,"3 embedded images");long[] offsets={padding.length,padding.length+jpg.length+3,padding.length+jpg.length+3+png.length};byte[][] originals={jpg,png,webp};String[] exts={"jpg","png","webp"};
        for(int i=0;i<3;i++){Carver.Hit h=r.hits.get(i);check(h.offset==offsets[i],"offset");check(h.extension.equals(exts[i]),"format");check(h.length==originals[i].length,"length");ByteArrayOutputStream b=new ByteArrayOutputStream();check(Carver.copyRange(new ByteArrayInputStream(all),b,h.offset,h.length,h.sha256)==h.length,"copy length");check(Arrays.equals(b.toByteArray(),originals[i]),"identical extracted bytes");}
        check(scan(Arrays.copyOf(jpg,jpg.length-2)).hits.isEmpty(),"truncated JPEG");check(scan(Arrays.copyOf(png,png.length-1)).hits.isEmpty(),"truncated PNG");check(scan(Arrays.copyOf(webp,webp.length-1)).hits.isEmpty(),"truncated WebP");byte[] bad=png.clone();bad[bad.length-1]^=1;check(scan(bad).hits.isEmpty(),"bad PNG CRC");check(scan(new byte[]{-1,-40,-1,-39}).hits.isEmpty(),"fake JPEG");check(scan(new byte[200000]).hits.isEmpty(),"zero data");check(Carver.scan(new ByteArrayInputStream(all),100,100,()->false).limited,"scan limit");check(Carver.scan(new ByteArrayInputStream(all),all.length+1,1,()->false).hits.size()==1,"hit limit");check(Carver.scan(new ByteArrayInputStream(all),all.length,100,()->true).bytes==0,"cancelled");byte[] changed=all.clone();changed[padding.length+10]^=1;boolean caught=false;try{Carver.Hit h=r.hits.get(0);Carver.copyRange(new ByteArrayInputStream(changed),new ByteArrayOutputStream(),h.offset,h.length,h.sha256);}catch(IOException e){caught=true;}check(caught,"changed data detected");
        InputStream tiny=new FilterInputStream(new ByteArrayInputStream(all)){public int read(byte[] b,int o,int l)throws IOException{return super.read(b,o,Math.min(l,7));}public long skip(long n){return 0;}};check(Carver.scan(tiny,all.length+1,100,()->false).hits.size()==3,"short reads");
        Random random=new Random(42);for(int i=0;i<200;i++){byte[] fuzz=new byte[random.nextInt(4096)];random.nextBytes(fuzz);scan(fuzz);}check(true,"200 malformed inputs");
        System.out.println("Carver tests passed: "+checks+" assertions, including 200 randomized inputs");
    }
}
