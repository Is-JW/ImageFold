package local.imagefold;

import android.app.*;
import android.os.*;
import android.content.*;
import android.database.*;
import android.graphics.*;
import android.net.Uri;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import android.util.Size;
import java.util.*;

public class Watch extends Service {
    final Handler main=new Handler(Looper.getMainLooper());
    final Set<String> checked=new HashSet<>();
    volatile boolean closed;
    final Map<String,Long> baseline=new HashMap<>();
    Uri latest;
    final ArrayList<Uri> batch=new ArrayList<>();
    boolean viewed,collapsed;
    static Watch active;
    static boolean previewOpen;
    static void hideForPreview(boolean hide){
        previewOpen=hide;
        if(active!=null && active.panel!=null)active.panel.setVisibility(hide?View.GONE:View.VISIBLE);
    }
    boolean busy,again;
    ContentObserver observer;
    WindowManager windows;
    LinearLayout panel;
    TextView caption;
    ImageView picture;
    final Runnable refresh=()->requestScan();
    public IBinder onBind(Intent i){return null;}
    public void onCreate(){
        super.onCreate();
        active=this;
        for(String volume:MediaStore.getExternalVolumeNames(this))
            baseline.put(volume,MediaStore.getGeneration(this,volume));
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("watch","相册监看",NotificationManager.IMPORTANCE_LOW));
        PendingIntent app=PendingIntent.getActivity(this,0,new Intent(this,Main.class),PendingIntent.FLAG_IMMUTABLE);
        startForeground(1,new Notification.Builder(this,"watch").setSmallIcon(android.R.drawable.ic_menu_gallery)
            .setContentTitle("图片还原正在监看相册").setContentIntent(app).setOngoing(true).build());
        windows=getSystemService(WindowManager.class);
        panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(Ui.shape(this,Ui.INK,18));panel.setElevation(Ui.d(this,6));Ui.pad(panel,8,6);
        caption=Ui.label(this,"收图中",13,Ui.LILAC,true);caption.setGravity(Gravity.CENTER);panel.addView(caption);
        picture=new ImageView(this);picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        picture.setBackground(Ui.shape(this,Ui.SOFT,12));picture.setClipToOutline(true);
        panel.addView(picture,Ui.d(this,116),Ui.d(this,92));picture.setVisibility(View.GONE);
        panel.setOnClickListener(v->openBatch());
        if(previewOpen)panel.setVisibility(View.GONE);
        WindowManager.LayoutParams lp=new WindowManager.LayoutParams(-2,-2,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.TRANSLUCENT);
        lp.gravity=Gravity.TOP|Gravity.LEFT;lp.y=Ui.d(this,96);
        lp.x=Math.max(0,getResources().getDisplayMetrics().widthPixels-Ui.d(this,136));
        panel.setOnTouchListener(new View.OnTouchListener(){
            float x,y;int left,top;boolean drag;
            public boolean onTouch(View v,MotionEvent e){
                switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:
                    x=e.getRawX();y=e.getRawY();
                    int widthNow=getResources().getDisplayMetrics().widthPixels;
                    left=Math.min(lp.x,Math.max(0,widthNow-panel.getWidth()));top=lp.y;drag=false;return true;
                case MotionEvent.ACTION_MOVE:
                    float dx=e.getRawX()-x,dy=e.getRawY()-y;
                    if(!drag && Math.hypot(dx,dy)<ViewConfiguration.get(Watch.this).getScaledTouchSlop())return true;
                    drag=true;android.util.DisplayMetrics area=getResources().getDisplayMetrics();
                    lp.x=Math.max(0,Math.min(area.widthPixels-panel.getWidth(),left+(int)dx));
                    lp.y=Math.max(0,Math.min(area.heightPixels-panel.getHeight(),top+(int)dy));
                    windows.updateViewLayout(panel,lp);return true;
                case MotionEvent.ACTION_UP:
                    if(!drag){v.performClick();return true;}
                    int width=getResources().getDisplayMetrics().widthPixels;
                    if(lp.x<Ui.d(Watch.this,24)||lp.x+panel.getWidth()>width-Ui.d(Watch.this,24)){
                        boolean right=lp.x>width/2-panel.getWidth()/2;collapsed=true;
                        picture.setVisibility(View.GONE);caption.setText(batch.isEmpty()?"收图中":batch.size()+" 张");
                        lp.x=right?width:0;windows.updateViewLayout(panel,lp);
                    }return true;
                default:return true;
                }
            }
        });
        try{windows.addView(panel,lp);}catch(RuntimeException e){stopSelf();return;}
        observer=new ContentObserver(main){public void onChange(boolean self){main.removeCallbacks(refresh);main.postDelayed(refresh,450);}};
        getContentResolver().registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,true,observer);
        requestScan();
    }
    void openBatch(){
        if(latest==null){startActivity(new Intent(this,Main.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));return;}
        Intent viewer=Preview.intent(this,latest,true);
        try{
            java.io.File file=java.io.File.createTempFile("receipt-",".list",getCacheDir());
            try(java.io.PrintWriter w=new java.io.PrintWriter(file)){
                for(int n=batch.size()-1;n>=0;n--)w.println(batch.get(n));
            }
            viewer.putExtra("batch",file.getName());
        }catch(java.io.IOException ignored){}
        viewed=true;collapsed=false;picture.setVisibility(View.GONE);caption.setText("最近 "+batch.size()+" 张");
        startActivity(viewer.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
    }
    public int onStartCommand(Intent i,int f,int id){return START_NOT_STICKY;}
    void requestScan(){
        if(closed)return;
        if(busy){again=true;return;}
        busy=true;
        Library.worker.execute(()->{try{scan();}catch(Exception e){message("请检查照片权限");}
            finally{main.post(()->{busy=false;if(again){again=false;requestScan();}});}});
    }
    void message(String s){main.post(()->{if(!closed)caption.setText(s);});}
    void scan(){
        for(String volume:MediaStore.getExternalVolumeNames(this)){
            Uri collection=MediaStore.Images.Media.getContentUri(volume);
            try(Cursor c=getContentResolver().query(collection,new String[]{"_id","generation_added"},
                "is_pending=0 AND generation_added>? AND (relative_path IS NULL OR relative_path NOT IN (?,?,?))",
                new String[]{Long.toString(baseline.computeIfAbsent(volume,v->MediaStore.getGeneration(this,v))),Library.ENCODED,Library.DECODED,Library.LEGACY},"date_added ASC")){
                if(c==null)continue;
                while(!closed && c.moveToNext()){
                    Uri source=ContentUris.withAppendedId(collection,c.getLong(0));
                    String k=source+"#"+c.getLong(1);
                    if(checked.contains(k))continue;
                    try{
                        if(!Library.marked(this,source)){checked.add(k);continue;}
                        Bitmap thumb=Library.thumbnail(this,source,true,480);
                        checked.add(k);
                        boolean moved=false;
                        try {moved=Library.move(this,source);}
                        catch(Exception needsGrant){
                            Library.pending(this).edit().putString(source.toString(),c.getString(1)).apply();
                        }
                        
                        main.post(()->{if(!closed){if(viewed){batch.clear();viewed=false;}
                            batch.add(source);latest=source;picture.setImageBitmap(thumb);
                            picture.setVisibility(collapsed?View.GONE:View.VISIBLE);
                            caption.setText(collapsed?batch.size()+" 张":"本次收到 "+batch.size()+" 张");}});
                    }catch(Exception e){message("部分图片处理失败");}
                }
            }
        }
    }
    public void onDestroy(){
        closed=true;active=null;main.removeCallbacks(refresh);
        if(observer!=null)getContentResolver().unregisterContentObserver(observer);
        if(panel!=null && panel.isAttachedToWindow())windows.removeView(panel);
        super.onDestroy();
    }
}