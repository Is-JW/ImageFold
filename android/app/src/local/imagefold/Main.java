package local.imagefold;

import android.app.*;
import android.os.*;
import android.net.Uri;
import android.content.*;
import android.provider.Settings;
import android.widget.*;
import android.content.pm.PackageManager;
import java.util.*;

public class Main extends Files {
    String permission(){return Build.VERSION.SDK_INT>=33?"android.permission.READ_MEDIA_IMAGES":"android.permission.READ_EXTERNAL_STORAGE";}
    public void onCreate(Bundle state){
        super.onCreate(state);
        if(state==null)receive(getIntent());
    }
    private void receive(Intent i){
        ArrayList<Uri> inputs=new ArrayList<>();
        if(Intent.ACTION_SEND.equals(i.getAction())){
            Object u=i.getParcelableExtra(Intent.EXTRA_STREAM);if(u instanceof Uri)inputs.add((Uri)u);
        }else if(Intent.ACTION_SEND_MULTIPLE.equals(i.getAction())){
            ArrayList<?> items=i.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if(items!=null)for(Object o:items)if(o instanceof Uri)inputs.add((Uri)o);
        }else return;
        collectClip(i,inputs);
        inputs.removeIf(u->!"content".equals(u.getScheme()));
        batch(new ArrayList<>(new LinkedHashSet<>(inputs)),false,true);
    }
    static void collectClip(Intent i,ArrayList<Uri> list){
        ClipData clips=i.getClipData();
        if(clips!=null)for(int n=0;n<clips.getItemCount();n++){
            Uri u=clips.getItemAt(n).getUri();if(u!=null)list.add(u);
        }
    }
    void pick(){
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*")
            .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true),11);
    }
    void enable(){
        if(checkSelfPermission(permission())!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{permission()},2);return;}
        if(!Settings.canDrawOverlays(this)){
            startActivityForResult(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())),3);return;
        }
        startForegroundService(new Intent(this,Watch.class));note("已开启收图悬浮窗");
    }
    public void onRequestPermissionsResult(int q,String[] p,int[] g){
        super.onRequestPermissionsResult(q,p,g);
        if(q==2 && g.length>0 && g[0]==0)enable();else note("请授予照片访问权限以监看收图");
    }
    protected void onActivityResult(int q,int result,Intent data){
        super.onActivityResult(q,result,data);
        if(q==3 && Settings.canDrawOverlays(this))enable();
        if(q==11 && result==RESULT_OK && data!=null){
            ArrayList<Uri> items=new ArrayList<>();if(data.getData()!=null)items.add(data.getData());
            collectClip(data,items);batch(new ArrayList<>(new LinkedHashSet<>(items)),false,false);
        }
    }
}