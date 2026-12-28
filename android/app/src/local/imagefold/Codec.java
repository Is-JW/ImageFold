package local.imagefold;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.*;
import java.util.*;
import java.util.zip.CRC32;
import java.nio.charset.StandardCharsets;

final class Codec {
    static final long SIGNATURE = 0x89504e470d0a1a0aL;
    static final byte[] MARK = "ImageFold\0shuffle-v1".getBytes(StandardCharsets.US_ASCII);

    static boolean marked(InputStream input)throws IOException{return parse(input)!=null;}
    static int[] parse(InputStream input)throws IOException{
        DataInputStream in=new DataInputStream(input);
        try{
            if(in.readLong()!=SIGNATURE || in.readInt()!=13 || in.readInt()!=0x49484452)return null;
            int w=in.readInt(),h=in.readInt();in.readFully(new byte[9]);
            int n=in.readInt(),type=in.readInt();
            if(type==0x74455874 && n==MARK.length){
                byte[] value=new byte[n];in.readFully(value);
                return Arrays.equals(value,MARK)&&in.readInt()==markerCrc()?new int[0]:null;
            }
            if(type!=0x69664d4b || n<20 || n>516 || n%16!=4 || in.readInt()!=1)return null;
            int[] boxes=new int[n/4-1];
            for(int i=0;i<boxes.length;i++)boxes[i]=in.readInt();
            return in.readInt()==crc(body(boxes)) && valid(boxes,w,h)?boxes:null;
        }catch(EOFException e){return null;}
    }
    static byte[] body(int[] boxes){
        java.nio.ByteBuffer b=java.nio.ByteBuffer.allocate(8+boxes.length*4);
        b.putInt(0x69664d4b).putInt(1);
        for(int x:boxes)b.putInt(x);
        return b.array();
    }
    static int crc(byte[] b){CRC32 c=new CRC32();c.update(b);return (int)c.getValue();}
    static boolean valid(int[] a,int w,int h){
        if(a.length>128||a.length%4!=0||w<=0||h<=0||(long)w*h>24000000)return false;
        long total=0;
        for(int i=0;i<a.length;i+=4){
            int x=a[i],y=a[i+1],b=a[i+2],d=a[i+3];
            if(x<0||y<0||b<2||d<2||x>w-b||y>h-d)return false;
            total+=(long)b*d;
        }
        return total<=4L*w*h;
    }
    static Bitmap local(Bitmap src,int[] a,boolean restore)throws IOException{
        int w=src.getWidth(),h=src.getHeight();
        if(!valid(a,w,h))throw new IOException("蒙版范围无效");
        Bitmap dst=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        int[] row=new int[w];
        for(int y=0;y<h;y++){src.getPixels(row,0,w,0,y,w,1);dst.setPixels(row,0,w,0,y,w,1);}
        for(int k=0;k<a.length;k+=4){
            int i=restore?a.length-4-k:k,b=a[i+2],d=a[i+3],n=b*d;
            int[] order=order(n,1729),temp=new int[n],result=new int[n];
            dst.getPixels(temp,0,b,a[i],a[i+1],b,d);
            for(int j=0;j<n;j++)result[restore?j:order[j]]=temp[restore?order[j]:j];
            dst.setPixels(result,0,b,a[i],a[i+1],b,d);
        }
        return dst;
    }
    static int markerCrc() {
        CRC32 crc = new CRC32();
        crc.update(new byte[]{116,69,88,116});
        crc.update(MARK);
        return (int)crc.getValue();
    }
    static void write(Bitmap bitmap, OutputStream out, boolean mark,int[] boxes) throws IOException {
        // Insert the version marker while streaming the platform PNG encoder's output.
        OutputStream sink = mark ? new FilterOutputStream(out) {
            int header = 33;
            public void write(int b) throws IOException { write(new byte[]{(byte)b},0,1); }
            public void write(byte[] bytes,int start,int count) throws IOException {
                if (header > 0) {
                    int take = Math.min(header,count);
                    out.write(bytes,start,take);
                    header -= take; start += take; count -= take;
                    if (header == 0) {
                        DataOutputStream data = new DataOutputStream(out);
                        if(boxes!=null && boxes.length>0){
                            byte[] b=body(boxes);data.writeInt(b.length-4);data.write(b);data.writeInt(crc(b));
                        }else{
                        data.writeInt(MARK.length); data.writeInt(0x74455874);
                        data.write(MARK); data.writeInt(markerCrc());}
                    }
                }
                out.write(bytes,start,count);
            }
        } : out;
        if (!bitmap.compress(Bitmap.CompressFormat.PNG,100,sink)) throw new IOException("PNG 写入失败");
        sink.flush();
    }
    static int[] order(int size, long seed) {
        Random random = new Random(seed);
        int[] a = new int[size];
        for (int i=0;i<size;i++) a[i]=i;
        for (int i=size-1;i>0;i--) {
            int j=random.nextInt(i+1), tmp=a[i]; a[i]=a[j]; a[j]=tmp;
        }
        return a;
    }
    static Bitmap thumbnail(Bitmap src,int maxSide) {
        int w=src.getWidth(),h=src.getHeight();
        double scale=Math.min(1.0,(double)maxSide/Math.max(w,h));
        int tw=Math.max(1,(int)(w*scale)),th=Math.max(1,(int)(h*scale));
        int[] cols=order(w,721),rows=order(h,978),input=new int[w],output=new int[tw];
        Bitmap thumb=Bitmap.createBitmap(tw,th,Bitmap.Config.ARGB_8888);
        for(int y=0;y<th;y++){
            int sy=(int)((long)y*h/th);
            src.getPixels(input,0,w,0,rows[sy],w,1);
            for(int x=0;x<tw;x++) output[x]=input[cols[(int)((long)x*w/tw)]];
            thumb.setPixels(output,0,tw,0,y,tw,1);
        }
        return thumb;
    }
    static Bitmap transform(Bitmap src, boolean restore) {
        int w=src.getWidth(), h=src.getHeight();
        int[] cols=order(w,721), rows=order(h,978), input=new int[w], result=new int[w];
        Bitmap dst=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        for (int y=0;y<h;y++) {
            src.getPixels(input,0,w,0,restore ? rows[y] : y,w,1);
            for (int x=0;x<w;x++) {
                if (restore) result[x]=input[cols[x]];
                else result[cols[x]]=input[x];
            }
            dst.setPixels(result,0,w,0,restore ? y : rows[y],w,1);
        }
        return dst;
    }
}