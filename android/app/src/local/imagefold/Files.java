package local.imagefold;

import android.app.*;
import android.content.*;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.util.LruCache;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;

public abstract class Files extends Activity {
    abstract void pick();
    abstract void enable();
    final ExecutorService reader=Executors.newSingleThreadExecutor();
    final Handler main=new Handler(Looper.getMainLooper());
    final LinkedHashSet<Uri> selection=new LinkedHashSet<>();
    final LruCache<String,Bitmap> thumbs=new LruCache<String,Bitmap>(8*1024*1024){
        protected int sizeOf(String k,Bitmap b){return b.getByteCount();}
    };
    final Runnable reload=this::refresh;
    final ContentObserver changes=new ContentObserver(main){public void onChange(boolean self){
        main.removeCallbacks(reload);main.postDelayed(reload,180);
    }};
    final ArrayList<Album> pictures=new ArrayList<>();
    GridView grid; LinearLayout actions,footer; DisplayMode mode;
    TextView count,empty; Button add,encodedTab,decodedTab;
    ArrayAdapter<Album> adapter;
    boolean decoded; volatile int revision;
    Uri returnTo; int initialPosition,initialOffset;
    void note(String msg){Toast.makeText(this,msg,Toast.LENGTH_SHORT).show();}
    public void onCreate(Bundle state){
        super.onCreate(state);Ui.page(this,false);
        if(state!=null){
            decoded=state.getBoolean("decoded");initialPosition=state.getInt("position");initialOffset=state.getInt("offset");
            ArrayList<Uri> chosen=state.getParcelableArrayList("chosen");if(chosen!=null)selection.addAll(chosen);
        }
        LinearLayout page=new LinearLayout(this);page.setOrientation(1);page.setBackgroundColor(Ui.PAPER);Ui.pad(page,16,10);
        LinearLayout header=Ui.row(this);
        Ui.flex(header,Ui.label(this,"图片库",32,Ui.INK,true));
        Button menu=Ui.button(this,"设置",Ui.SOFT,Ui.INK);header.addView(menu);menu.setOnClickListener(v->settings(menu));
        page.addView(header);Ui.gap(page,16);
        LinearLayout tabs=Ui.row(this);tabs.setBackground(Ui.shape(this,Ui.SOFT,19));Ui.pad(tabs,4,4);
        encodedTab=tab(tabs,"加密",false);decodedTab=tab(tabs,"已解密",true);page.addView(tabs);
        LinearLayout tools=Ui.row(this);Ui.pad(tools,2,8);
        count=Ui.label(this,"读取中",14,Ui.SUB,false);Ui.flex(tools,count);
        mode=new DisplayMode(this);mode.setTextColor(Ui.SUB);mode.setTextSize(14);tools.addView(mode);page.addView(tools);
        FrameLayout content=new FrameLayout(this);page.addView(content,new LinearLayout.LayoutParams(-1,0,1));
        grid=new GridView(this);grid.setNumColumns(GridView.AUTO_FIT);grid.setColumnWidth(Ui.d(this,98));
        grid.setVerticalSpacing(Ui.d(this,5));grid.setHorizontalSpacing(Ui.d(this,5));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);grid.setVerticalScrollBarEnabled(false);
        adapter=new ArrayAdapter<Album>(this,android.R.layout.simple_list_item_1,pictures){
            public View getView(int pos,View reused,ViewGroup parent){return tile(getItem(pos),(FrameLayout)reused);}
        };
        grid.setAdapter(adapter);content.addView(grid);
        empty=Ui.label(this,"",16,Ui.SUB,false);empty.setGravity(Gravity.CENTER);content.addView(empty);
        mode.onChange(()->adapter.notifyDataSetChanged());
        grid.setOnItemClickListener((p,v,i,id)->{
            Album item=pictures.get(i);
            if(!selection.isEmpty())toggle(item.uri);
            else startActivityForResult(Preview.intent(this,item.uri,!decoded).putExtra("album",true),22);
        });
        grid.setOnItemLongClickListener((p,v,i,id)->{toggle(pictures.get(i).uri);return true;});
        footer=new LinearLayout(this);footer.setOrientation(1);Ui.pad(footer,0,8);page.addView(footer);
        add=Ui.button(this,"全图加密",Ui.INK,Ui.WHITE);add.setOnClickListener(v->pick());LinearLayout choices=Ui.row(this);footer.addView(choices);Ui.flex(choices,add);Ui.gap(choices,8);
        Button mask=Ui.button(this,"局部蒙版",Ui.LILAC,Ui.INK);Ui.flex(choices,mask);
        mask.setOnClickListener(v->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE),31));
        actions=Ui.row(this);footer.addView(actions);
        setContentView(page);updateControls();
    }
    void settings(View anchor){
        PopupMenu m=new PopupMenu(this,anchor);
        boolean running=Watch.active!=null;
        m.getMenu().add(running?"关闭收图悬浮窗":"开启收图悬浮窗").setOnMenuItemClickListener(i->{
            if(running)stopService(new Intent(this,Watch.class));else enable();return true;
        });
        m.getMenu().add("处理待移动图片").setOnMenuItemClickListener(i->{Preview.openPending(this);return true;});
        m.show();
    }
    Button tab(LinearLayout parent,String name,boolean value){
        Button b=Ui.button(this,name,Ui.SOFT,Ui.INK);Ui.flex(parent,b);
        b.setOnClickListener(v->{if(decoded!=value){decoded=value;selection.clear();pictures.clear();
            initialPosition=0;initialOffset=0;returnTo=null;adapter.notifyDataSetChanged();updateControls();refresh();}});
        return b;
    }
    FrameLayout tile(Album item,FrameLayout frame){
        ImageView image;TextView mark;
        if(frame==null){
            frame=new FrameLayout(this);frame.setBackground(Ui.shape(this,Ui.SOFT,10));frame.setClipToOutline(true);
            image=new ImageView(this);image.setScaleType(ImageView.ScaleType.CENTER_CROP);frame.addView(image);
            mark=Ui.label(this,"✓",16,Ui.WHITE,true);mark.setGravity(Gravity.CENTER);mark.setBackground(Ui.shape(this,Ui.ACCENT,15));
            FrameLayout.LayoutParams badge=new FrameLayout.LayoutParams(Ui.d(this,26),Ui.d(this,26),Gravity.TOP|Gravity.END);
            badge.setMargins(4,6,6,4);frame.addView(mark,badge);
        }else{image=(ImageView)frame.getChildAt(0);mark=(TextView)frame.getChildAt(1);}
        frame.setLayoutParams(new AbsListView.LayoutParams(-1,Math.max(Ui.d(this,98),grid.getColumnWidth())));
        boolean selected=selection.contains(item.uri);
        mark.setVisibility(selected?View.VISIBLE:View.GONE);image.setAlpha(selected?.72f:1f);
        frame.setContentDescription(item.name+(selected?"，已选择":""));
        boolean restore=!decoded && mode.isChecked();
        String key=item.uri+"#"+item.generation+"#"+restore;image.setTag(key);
        Bitmap cached=thumbs.get(key);image.setImageBitmap(cached);
        if(cached==null){
            int request=revision;
            Library.worker.execute(()->{
                if(request!=revision)return;
                try{
                    Bitmap b=Library.thumbnail(this,item.uri,restore,240);thumbs.put(key,b);
                    runOnUiThread(()->{if(request==revision && key.equals(image.getTag()))image.setImageBitmap(b);});
                }catch(Exception ignored){}
            });
        }
        return frame;
    }
    void toggle(Uri uri){if(!selection.remove(uri))selection.add(uri);updateControls();adapter.notifyDataSetChanged();}
    void updateControls(){
        boolean multi=!selection.isEmpty();
        Ui.paint(encodedTab,decoded?Ui.SOFT:Ui.WHITE,decoded?Ui.SUB:Ui.INK);
        Ui.paint(decodedTab,decoded?Ui.WHITE:Ui.SOFT,decoded?Ui.INK:Ui.SUB);
        mode.setVisibility(decoded?View.GONE:View.VISIBLE);
        count.setText(multi?"已选 "+selection.size()+" 张":pictures.size()+" 张图片");
        ((View)add.getParent()).setVisibility(multi?View.GONE:View.VISIBLE);actions.setVisibility(multi?View.VISIBLE:View.GONE);
        actions.removeAllViews();
        if(multi){
            action("取消",()->clearSelection());action(decoded?"分享":"分享原件",()->share());
            if(!decoded)action("解密保存",()->batch(new ArrayList<>(selection),true,true));
            action("删除",()->deleteSelection());
        }
        empty.setText(decoded?"还没有保存的解密图":"选择全图加密或局部蒙版添加图片");
        empty.setVisibility(pictures.isEmpty()?View.VISIBLE:View.GONE);
    }
    void action(String name,Runnable fn){
        Button b=Ui.button(this,name,Ui.SOFT,Ui.INK);b.setPadding(2,0,2,0);
        if(actions.getChildCount()>0)Ui.gap(actions,4);Ui.flex(actions,b);b.setOnClickListener(v->fn.run());
    }
    void clearSelection(){selection.clear();updateControls();adapter.notifyDataSetChanged();}
    void share(){
        ArrayList<Uri> files=new ArrayList<>(selection);
        Intent out=new Intent(files.size()==1?Intent.ACTION_SEND:Intent.ACTION_SEND_MULTIPLE).setType("image/png");
        if(files.size()==1)out.putExtra(Intent.EXTRA_STREAM,files.get(0));else out.putParcelableArrayListExtra(Intent.EXTRA_STREAM,files);
        ClipData clip=ClipData.newRawUri("图片",files.get(0));for(int n=1;n<files.size();n++)clip.addItem(new ClipData.Item(files.get(n)));
        out.setClipData(clip);out.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try{startActivity(Intent.createChooser(out,decoded?"分享已解密图片":"分享乱序原件"));}catch(RuntimeException e){note("无法打开分享面板");}
    }
    void deleteSelection(){
        try{PendingIntent confirm=MediaStore.createDeleteRequest(getContentResolver(),new ArrayList<>(selection));
            startIntentSenderForResult(confirm.getIntentSender(),21,null,0,0,0);}
        catch(Exception e){note("无法请求删除，请减少选择数量后重试");}
    }
    void batch(ArrayList<Uri> files,boolean restore,boolean confirm){
        if(files.isEmpty()){note("没有可读取的图片");return;}
        if(confirm){
            new AlertDialog.Builder(this).setMessage(restore?"将选中的 "+files.size()+" 张图片保存到「已解密」？":
                "将分享的 "+files.size()+" 张图片加入图片库？已有混淆标记的图片会原样导入，其他图片将全图加密。").setNegativeButton("取消",null)
                .setPositiveButton(restore?"保存":"导入",(d,w)->batch(files,restore,false)).show();return;
        }
        if(restore)clearSelection();else if(decoded)encodedTab.performClick();
        note("正在处理 "+files.size()+" 张图片");
        Library.worker.execute(()->{
            int done=0;for(Uri u:files){try{Library.convert(this,u,restore);done++;}catch(Exception failed){}}
            String msg="已"+(restore?"保存 ":"导入 ")+done+" 张"+(done==files.size()?"":"，失败 "+(files.size()-done)+" 张");
            main.post(()->Toast.makeText(getApplicationContext(),msg,Toast.LENGTH_LONG).show());
        });
    }
    public void onBackPressed(){if(selection.isEmpty())super.onBackPressed();else clearSelection();}
    protected void onResume(){super.onResume();mode.sync();getContentResolver().registerContentObserver(Library.MEDIA,true,changes);refresh();}
    protected void onPause(){getContentResolver().unregisterContentObserver(changes);main.removeCallbacks(reload);super.onPause();}
    protected void onDestroy(){revision++;reader.shutdownNow();thumbs.evictAll();super.onDestroy();}
    protected void onSaveInstanceState(Bundle b){
        super.onSaveInstanceState(b);b.putBoolean("decoded",decoded);b.putInt("position",grid.getFirstVisiblePosition());
        b.putInt("offset",grid.getChildCount()==0?0:grid.getChildAt(0).getTop());b.putParcelableArrayList("chosen",new ArrayList<>(selection));
    }
    protected void onActivityResult(int q,int result,Intent data){
        super.onActivityResult(q,result,data);
        if(result==RESULT_OK && q==31 && data!=null && data.getData()!=null)startActivityForResult(new Intent(this,MaskEditor.class).setData(data.getData()),32);
        if(result==RESULT_OK && q==32){if(decoded)encodedTab.performClick();refresh();note("已保存 · 关闭解密预览可查看混淆效果");}
        if(result==RESULT_OK && q==21)clearSelection();
        if(q==22 && data!=null)returnTo=data.getData();
    }
    void refresh(){
        int request=++revision;boolean album=decoded;
        reader.execute(()->{try{
            ArrayList<Album> rows=Album.read(this,album);
            runOnUiThread(()->{
                if(request!=revision)return;
                int pos=pictures.isEmpty()?initialPosition:grid.getFirstVisiblePosition();
                int offset=grid.getChildCount()==0?initialOffset:grid.getChildAt(0).getTop();
                int last=grid.getLastVisiblePosition();Set<Uri> present=new HashSet<>();
                for(int i=0;i<rows.size();i++){Uri u=rows.get(i).uri;present.add(u);
                    if(u.equals(returnTo) && (i<pos || i>last)){pos=i;offset=0;}}
                returnTo=null;selection.retainAll(present);pictures.clear();pictures.addAll(rows);
                adapter.notifyDataSetChanged();grid.setSelectionFromTop(pos,offset);updateControls();
            });
        }catch(Exception e){runOnUiThread(()->{if(request==revision){empty.setVisibility(View.VISIBLE);empty.setText("读取失败，请检查照片权限");}});}});
    }
}

