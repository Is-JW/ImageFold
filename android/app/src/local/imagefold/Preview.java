package local.imagefold;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.util.*;

public class Preview extends Activity {
    private Uri source;
    private boolean encoded;
    private Button move, save;
    private PhotoView image;
    private TextView position;
    private final ArrayList<Uri> pages=new ArrayList<>();
    private final Set<Uri> savedPages=new HashSet<>();
    private int index;
    private DisplayMode mode;
    private boolean saved, saving;
    private volatile int renderSequence;
    private TextView status;
    private static final int WRITE=3;

    static Intent intent(Context c,Uri file,boolean encoded) {
        return new Intent(c,Preview.class).setData(file).putExtra("encoded",encoded);
    }
    static void openPending(Activity a) {
        for(String key:Library.pending(a).getAll().keySet()){
            Uri uri=Uri.parse(key);
            if(stillPending(a,uri)){a.startActivity(intent(a,uri,true));return;}
        }
        Toast.makeText(a,"没有待移动的图片",Toast.LENGTH_SHORT).show();
    }
    static boolean stillPending(Context c,Uri uri){
        String expected=Library.pending(c).getString(uri.toString(),null);
        if(expected==null)return false;
        try(Cursor row=c.getContentResolver().query(uri,new String[]{"generation_added","relative_path"},null,null,null)){
            if(row!=null && row.moveToFirst() && expected.equals(row.getString(0)) &&
                !Library.ENCODED.equals(row.getString(1)))return true;
        }catch(RuntimeException unavailable){return false;}
        Library.pending(c).edit().remove(uri.toString()).apply();return false;
    }
    public void onCreate(Bundle state){
        super.onCreate(state);
        source=getIntent().getData();encoded=getIntent().getBooleanExtra("encoded",true);
        if(source==null){finish();return;}
        Ui.page(this,true);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if(state!=null && state.getParcelable("source")!=null)source=state.getParcelable("source");
        if(state!=null && state.getParcelableArrayList("savedPages")!=null)
            savedPages.addAll(state.<Uri>getParcelableArrayList("savedPages"));
        LinearLayout page=new LinearLayout(this);page.setOrientation(1);page.setBackgroundColor(Ui.NIGHT);
        LinearLayout header=Ui.row(this);Ui.pad(header,16,8);
        Button back=Ui.button(this,"‹  返回",0xff322f38,Ui.WHITE);back.setOnClickListener(v->finish());header.addView(back);
        position=Ui.label(this,"",16,Ui.WHITE,true);position.setGravity(Gravity.END);Ui.flex(header,position);page.addView(header);
        image=new PhotoView(this,this::step);
        page.addView(image,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout controls=new LinearLayout(this);controls.setOrientation(1);Ui.pad(controls,16,10);page.addView(controls);
        status=Ui.label(this,"",14,Ui.LILAC,false);controls.addView(status);
        mode=new DisplayMode(this);mode.setTextColor(Ui.WHITE);
        mode.setVisibility(encoded?View.VISIBLE:View.GONE);
        controls.addView(mode);
        LinearLayout bar=Ui.row(this);controls.addView(bar);
        save=Ui.button(this,"保存到已解密",Ui.LILAC,Ui.INK);save.setEnabled(false);Ui.flex(bar,save);
        move=Ui.button(this,"允许移入加密",0xff36313c,Ui.WHITE);bar.addView(move);
        move.setOnClickListener(v->requestMove());save.setOnClickListener(v->save());
        setContentView(page);pages.add(source);
        loadPages();
        mode.onChange(this::render);
        render();
    }
    void loadPages(){
        if(!getIntent().getBooleanExtra("album",false) && !getIntent().hasExtra("batch"))return;
        Library.worker.execute(()->{
            ArrayList<Uri> sequence=new ArrayList<>();
            try{
                if(getIntent().hasExtra("batch")){
                    try(java.io.BufferedReader r=new java.io.BufferedReader(new java.io.FileReader(
                        new java.io.File(getCacheDir(),getIntent().getStringExtra("batch"))))){
                        String line;while((line=r.readLine())!=null)sequence.add(Uri.parse(line));
                    }
                }else for(Album a:Album.read(this,!encoded))sequence.add(a.uri);
                runOnUiThread(()->{
                    if(isDestroyed()||isFinishing())return;
                    int found=sequence.indexOf(source);
                    if(found>=0){pages.clear();pages.addAll(sequence);index=found;counter();}
                });
            }catch(Exception ignored){}
        });
    }
    void counter(){position.setText((index+1)+" / "+pages.size());}
    void step(int direction){
        int next=index+direction;
        if(saving || next<0 || next>=pages.size())return;
        index=next;source=pages.get(index);render();
    }
    public void finish(){
        if(source!=null)setResult(RESULT_OK,new Intent().setData(source));
        if(getIntent().hasExtra("batch"))new java.io.File(getCacheDir(),getIntent().getStringExtra("batch")).delete();
        super.finish();
    }
    private void render(){
        final int request=++renderSequence;
        final Uri current=source;
        counter();saved=savedPages.contains(source);save.setText(saved?"已保存":"保存到已解密");
        move.setVisibility(stillPending(this,source)?View.VISIBLE:View.GONE);
        boolean restore=encoded && mode.isChecked();
        image.setImageDrawable(null);
        save.setVisibility(restore?View.VISIBLE:View.GONE);
        save.setEnabled(false);
        status.setText("正在载入…");
        Library.worker.execute(()->{
            if(request!=renderSequence)return;
            try{
                Bitmap frame=Library.thumbnail(this,current,restore,2048);
                runOnUiThread(()->{if(request!=renderSequence || isDestroyed() || isFinishing())return;
                    image.display(frame);status.setText(saved?"已保存到「已解密」":"");
                    save.setEnabled(restore && !saved && !saving);if(saved)save.setText("已保存");});
            }catch(Exception e){runOnUiThread(()->{if(request==renderSequence && !isDestroyed())status.setText("无法读取这张图片");});}
        });
    }
    protected void onResume(){super.onResume();Watch.hideForPreview(true);}
    protected void onPause(){Watch.hideForPreview(false);super.onPause();}
    protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putParcelable("source",source);b.putParcelableArrayList("savedPages",new ArrayList<>(savedPages));}
    void showError(String msg){runOnUiThread(()->{if(!isDestroyed())status.setText(msg);});}
    void save(){
        final Uri savingUri=source;
        saving=true;
        save.setEnabled(false);
        Library.worker.execute(()->{
            try{Library.convert(this,savingUri,true);
                runOnUiThread(()->{saving=false;saved=true;savedPages.add(savingUri);if(!isDestroyed()){save.setEnabled(false);save.setText("已保存");status.setText("已保存到「已解密」");}});
            }catch(Exception e){runOnUiThread(()->{saving=false;if(!isDestroyed()){save.setEnabled(mode.isChecked());status.setText("保存失败，请重试");}});}
        });
    }
    void requestMove(){
        try{
            if(!stillPending(this,source)){move.setVisibility(View.GONE);return;}
            PendingIntent grant=MediaStore.createWriteRequest(getContentResolver(),Collections.singletonList(source));
            startIntentSenderForResult(grant.getIntentSender(),WRITE,null,0,0,0);
        }catch(Exception e){showError("无法请求移动权限");}
    }
    protected void onActivityResult(int q,int result,Intent data){
        super.onActivityResult(q,result,data);
        if(q!=WRITE || result!=RESULT_OK)return;
        try{if(stillPending(this,source) && Library.marked(this,source))Library.move(this,source);
            move.setVisibility(View.GONE);status.setText("已移入「加密」");}
        catch(Exception e){showError("移动失败，来源文件仍可查看");}
    }
}