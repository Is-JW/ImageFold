package local.imagefold;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;
import java.util.*;

final class Album {
    final Uri uri;
    final String name;
    final long generation;
    Album(Uri u,String n,long g){uri=u;name=n;generation=g;}
    static ArrayList<Album> read(Context c,boolean decoded){
        String[] paths=decoded?new String[]{Library.DECODED,Library.LEGACY}:new String[]{Library.ENCODED,Library.ENCODED};
        ArrayList<Album> result=new ArrayList<>();
        try(Cursor cur=c.getContentResolver().query(Library.MEDIA,
            new String[]{"_id","_display_name","volume_name","generation_modified"},
            "relative_path IN (?,?) AND is_pending=0",paths,"date_added DESC, _id DESC")){
            if(cur==null)throw new IllegalStateException();
            while(cur.moveToNext()){
                Uri volume=MediaStore.Images.Media.getContentUri(cur.getString(2));
                result.add(new Album(ContentUris.withAppendedId(volume,cur.getLong(0)),cur.getString(1),cur.getLong(3)));
            }
        }
        return result;
    }
}