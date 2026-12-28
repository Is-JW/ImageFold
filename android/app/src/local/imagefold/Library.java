package local.imagefold;

import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.net.Uri;
import android.provider.MediaStore;
import java.io.*;
import java.util.*;

final class Library {
    static final String ENCODED="Pictures/加密/", DECODED="Pictures/已解密/", LEGACY="Pictures/被解密的/";
    static final Uri MEDIA=MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
    static final java.util.concurrent.ExecutorService worker=java.util.concurrent.Executors.newSingleThreadExecutor();
    static boolean marked(Context c,Uri uri) throws IOException {
        try(InputStream in=c.getContentResolver().openInputStream(uri)) {return in!=null && Codec.marked(in);}
    }
    static Bitmap read(Context c,Uri input) throws IOException {
        ContentResolver r=c.getContentResolver();
        BitmapFactory.Options bounds=new BitmapFactory.Options();
        bounds.inJustDecodeBounds=true;
        try(InputStream in=r.openInputStream(input)){BitmapFactory.decodeStream(in,null,bounds);}
        long count=(long)bounds.outWidth*bounds.outHeight;
        if(bounds.outWidth<1 || bounds.outHeight<1 || count>Math.min(24000000L,Runtime.getRuntime().maxMemory()/20))
            throw new IOException("图片过大或格式不受支持");
        Bitmap src;
        try(InputStream in=r.openInputStream(input)){src=BitmapFactory.decodeStream(in);}
        if(src==null) throw new IOException("无法读取图片");
        return src;
    }
    static int[] masks(Context c,Uri u)throws IOException{
        try(InputStream in=c.getContentResolver().openInputStream(u)){
            int[] a=in==null?null:Codec.parse(in);
            if(a==null)throw new IOException("图片缺少有效的还原标记");
            return a;
        }
    }
    static Bitmap thumbnail(Context c,Uri input,boolean restore,int size) throws IOException {
        if(!restore)return c.getContentResolver().loadThumbnail(input,new android.util.Size(size,size),null);
        Bitmap src=read(c,input);
        try{
            int[] a=masks(c,input);
            if(a.length==0)return Codec.thumbnail(src,size);
            Bitmap full=Codec.local(src,a,true);
            float f=(float)size/Math.max(full.getWidth(),full.getHeight());
            if(f>=1)return full;
            Bitmap small=Bitmap.createScaledBitmap(full,Math.max(1,Math.round(full.getWidth()*f)),Math.max(1,Math.round(full.getHeight()*f)),true);
            if(small!=full)full.recycle();
            return small;
        }finally{src.recycle();}
    }
    static Uri convert(Context c,Uri input,boolean restore) throws IOException {
        return convert(c,input,restore,restore?masks(c,input):null);
    }
    static Uri convert(Context c,Uri input,boolean restore,int[] boxes)throws IOException{
        ContentResolver r=c.getContentResolver();
        boolean importOnly=!restore && boxes==null && marked(c,input);
        Bitmap result=null;
        if(!importOnly){
            Bitmap src=read(c,input);
            try {result=boxes!=null && boxes.length>0?Codec.local(src,boxes,restore):Codec.transform(src,restore);} finally {src.recycle();}
        }
        Uri dest=null;
        try {
            ContentValues v=new ContentValues();
            v.put("_display_name",(restore?"还原-":"加密-")+UUID.randomUUID()+".png");
            v.put("mime_type","image/png");
            v.put("relative_path",restore?DECODED:ENCODED);
            v.put("is_pending",1);
            dest=r.insert(MediaStore.Images.Media.getContentUri("external_primary"),v);
            if(dest==null) throw new IOException("无法创建图片");
            try(OutputStream out=r.openOutputStream(dest)){
                if(importOnly){
                    try(InputStream in=r.openInputStream(input)){
                        byte[] buffer=new byte[32768];int n;
                        while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
                    }
                }else Codec.write(result,out,!restore,boxes);
            }
            v.clear(); v.put("is_pending",0);
            if(r.update(dest,v,null,null)!=1) throw new IOException("无法保存图片");
            Uri saved=dest; dest=null; return saved;
        } finally {
            if(result!=null)result.recycle();
            if(dest!=null) r.delete(dest,null,null);
        }
    }
    static android.content.SharedPreferences pending(Context c){return c.getSharedPreferences("pending_moves",0);}
    static boolean move(Context c,Uri uri) throws IOException {
        ContentValues fields=new ContentValues();
        fields.put("relative_path",ENCODED);
        if(c.getContentResolver().update(uri,fields,null,null)!=1)throw new IOException("无法移入加密目录");
        pending(c).edit().remove(uri.toString()).apply();
        return true;
    }
}
