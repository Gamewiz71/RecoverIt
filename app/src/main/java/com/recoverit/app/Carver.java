package com.recoverit.app;

import java.io.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.zip.CRC32;
import java.security.*;

/** Streaming image carving. No source writes, no whole-file buffering. */
public final class Carver {
    public static final long MAX_IMAGE = 64L*1024*1024;
    public static final class Hit {
        public final long offset,length; public final String extension,mime,sha256;
        Hit(long o,long l,String e,String h){offset=o;length=l;extension=e;mime="image/"+(e.equals("jpg")?"jpeg":e);sha256=h;}
    }
    public static final class Result {
        public final List<Hit> hits=new ArrayList<>(); public long bytes; public boolean limited;
    }
    private static MessageDigest digest(){try{return MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
    private static String hex(byte[] b){StringBuilder s=new StringBuilder();for(byte x:b)s.append(Character.forDigit((x&255)>>>4,16)).append(Character.forDigit(x&15,16));return s.toString();}
    private abstract static class Candidate {
        final long start; final String ext; final MessageDigest hash=digest();
        Candidate(long s,String e,byte[] header){start=s;ext=e;hash.update(header);}
        // -1 invalid, 0 ongoing, 1 complete
        abstract int accept(int b);
    }
    private static final class Jpeg extends Candidate {
        int state=0, marker, length, left; boolean sof,sos; int segmentIndex; int precision,height,width,components;
        Jpeg(long s){super(s,"jpg",new byte[]{(byte)255,(byte)216});}
        boolean frame(){return marker>=0xc0&&marker<=0xcf&&marker!=0xc4&&marker!=0xc8&&marker!=0xcc;}
        int next(int b){if(b==0xff)return 0;if(b==0xd9)return sof&&sos?1:-1;if(b==0x01){state=0;return 0;}if(b==0xd8||b==0||b<0xc0)return -1;if(b>=0xd0&&b<=0xd7)return -1;marker=b;state=2;return 0;}
        int finish(){if(frame()){if(precision<2||precision>16||height<=0||width<=0||components<1||components>4||length!=8+3*components)return -1;sof=true;}if(marker==0xda){if(!sof||length<6)return -1;sos=true;state=5;}else state=0;return 0;}
        int accept(int b){switch(state){case 0:if(b!=255)return -1;state=1;return 0;case 1:return next(b);case 2:length=b<<8;state=3;return 0;case 3:length|=b;if(length<2)return -1;left=length-2;segmentIndex=0;precision=height=width=components=0;state=4;return left==0?finish():0;case 4:if(frame()){switch(segmentIndex){case 0:precision=b;break;case 1:height=b<<8;break;case 2:height|=b;break;case 3:width=b<<8;break;case 4:width|=b;break;case 5:components=b;break;}}segmentIndex++;return --left==0?finish():0;case 5:if(b==255)state=6;return 0;case 6:if(b==255)return 0;if(b==0||(b>=0xd0&&b<=0xd7)){state=5;return 0;}return next(b);default:return -1;}}
    }
    private static final byte[] PNG={(byte)137,80,78,71,13,10,26,10};
    private static final class Png extends Candidate {
        int state=0,n=0,type; long len,left,expected; boolean first=true,idat=false; CRC32 crc=new CRC32(); int width,height;
        Png(long s){super(s,"png",PNG);}
        int accept(int b){switch(state){case 0:len=(len<<8)|b;if(++n==4){if(len>MAX_IMAGE)return -1;left=len;n=0;type=0;crc.reset();state=1;}return 0;case 1:if(!((b>=65&&b<=90)||(b>=97&&b<=122)))return -1;type=(type<<8)|b;crc.update(b);if(++n==4){if(first&&(type!=0x49484452||len!=13))return -1;if(!first&&type==0x49484452)return -1;if(type==0x49454e44&&len!=0)return -1;n=0;expected=0;state=left==0?3:2;}return 0;case 2:crc.update(b);if(first){long i=len-left;if(i<4)width=(width<<8)|b;else if(i<8)height=(height<<8)|b;}if(--left==0){state=3;n=0;}return 0;case 3:expected=(expected<<8)|b;if(++n==4){if(expected!=crc.getValue())return -1;if(first&&(width<=0||height<=0))return -1;if(type==0x49444154&&len>0)idat=true;if(type==0x49454e44)return idat?1:-1;first=false;len=0;n=0;state=0;}return 0;default:return -1;}}
    }
    private static final class Webp extends Candidate {
        long remaining,chunkLen,left; int n,type,state; boolean image;
        Webp(long s,byte[] h,long total){super(s,"webp",h);remaining=total-12;}
        int accept(int b){if(remaining<=0)return -1;remaining--;switch(state){case 0:type=(type<<8)|b;if(++n==4){n=0;chunkLen=0;state=1;}break;case 1:chunkLen|=(long)b<<(8*n);if(++n==4){left=chunkLen+(chunkLen&1);if(left>remaining)return -1;if((type==0x56503820&&chunkLen>=10)||(type==0x5650384c&&chunkLen>=5)||(type==0x414e4d46&&chunkLen>=16))image=true;n=0;if(left==0){state=0;type=0;}else state=2;}break;case 2:if(--left==0){state=0;type=0;}break;default:return -1;}return remaining==0?(state==0&&n==0&&image?1:-1):0;}
    }
    private static int at(byte[] ring,long pos,int back){return ring[(int)((pos-back+12)%12)]&255;}
    public static Result scan(InputStream input,long limit,int maxHits,BooleanSupplier stop) throws IOException {
        if(limit<0||maxHits<1)throw new IllegalArgumentException();Result r=new Result();byte[] ring=new byte[12],buf=new byte[65536];ArrayList<Candidate> active=new ArrayList<>();long pos=0;
        while(pos<limit&&!stop.getAsBoolean()&&r.hits.size()<maxHits){int count=input.read(buf,0,(int)Math.min(buf.length,limit-pos));if(count<0)break;if(count==0){int b=input.read();if(b<0)break;buf[0]=(byte)b;count=1;}
            for(int i=0;i<count;i++){if((i&1023)==0&&stop.getAsBoolean())break;int b=buf[i]&255;ring[(int)(pos%12)]=buf[i];
                for(int j=active.size()-1;j>=0;j--){Candidate c=active.get(j);if(pos-c.start+1>MAX_IMAGE){active.remove(j);r.limited=true;continue;}c.hash.update((byte)b);int verdict=c.accept(b);if(verdict!=0){active.remove(j);if(verdict==1&&r.hits.size()<maxHits)r.hits.add(new Hit(c.start,pos-c.start+1,c.ext,hex(c.hash.digest())));}}
                Candidate fresh=null;
                if(pos>=1&&at(ring,pos,1)==255&&b==216)fresh=new Jpeg(pos-1);
                if(pos>=7&&b==10){boolean match=true;for(int k=0;k<8;k++)if(at(ring,pos,7-k)!=(PNG[k]&255)){match=false;break;}if(match)fresh=new Png(pos-7);}
                if(pos>=11&&b==80&&at(ring,pos,11)==82&&at(ring,pos,10)==73&&at(ring,pos,9)==70&&at(ring,pos,8)==70&&at(ring,pos,3)==87&&at(ring,pos,2)==69&&at(ring,pos,1)==66){long total=8;for(int k=0;k<4;k++)total+=(long)at(ring,pos,7-k)<<(8*k);if(total>=20&&total<=MAX_IMAGE){byte[] h=new byte[12];for(int k=0;k<12;k++)h[k]=(byte)at(ring,pos,11-k);fresh=new Webp(pos-11,h,total);}}
                if(fresh!=null){if(active.size()<32)active.add(fresh);else r.limited=true;}
                pos++;if(r.hits.size()>=maxHits)break;
            }
        }
        r.bytes=pos;if(pos>=limit||r.hits.size()>=maxHits)r.limited=true;r.hits.sort(Comparator.comparingLong(h->h.offset));return r;
    }
    public static void skipExactly(InputStream in,long offset)throws IOException {if(offset<0)throw new IOException("Invalid offset");while(offset>0){long s=in.skip(offset);if(s>0)offset-=s;else if(in.read()<0)throw new EOFException("Source shortened");else offset--;}}
    public static long copyRange(InputStream in,OutputStream out,long offset,long length,String expected)throws IOException {
        if(length<0||length>MAX_IMAGE)throw new IOException("Invalid length");skipExactly(in,offset);MessageDigest md=digest();byte[] b=new byte[65536];long left=length;while(left>0){int n=in.read(b,0,(int)Math.min(left,b.length));if(n<0)throw new EOFException("Source shortened");if(n==0){int x=in.read();if(x<0)throw new EOFException("Source shortened");b[0]=(byte)x;n=1;}md.update(b,0,n);out.write(b,0,n);left-=n;}if(!hex(md.digest()).equals(expected))throw new IOException("Source changed since scan");out.flush();return length;
    }
}
