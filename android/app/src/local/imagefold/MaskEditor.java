package local.imagefold;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.util.Arrays;

public class MaskEditor extends Activity {
    int[] boxes=new int[0];
    Board board;
    Button save,undo,clear;
    TextView hint;
    boolean busy;
    public void onCreate(Bundle state){
        super.onCreate(state);Ui.page(this,true);
        if(state!=null)boxes=state.getIntArray("boxes");
        LinearLayout page=new LinearLayout(this);page.setOrientation(1);page.setBackgroundColor(Ui.NIGHT);Ui.pad(page,12,10);
        LinearLayout top=Ui.row(this);
        Button back=Ui.button(this,"返回",Ui.INK,Ui.WHITE);
        back.setOnClickListener(v->onBackPressed());top.addView(back);Ui.gap(top,10);
        Ui.flex(top,Ui.label(this,"局部蒙版",21,Ui.WHITE,true));page.addView(top);
        hint=Ui.label(this,"正在载入图片…",14,Ui.LILAC,false);Ui.pad(hint,2,8);page.addView(hint);
        board=new Board();page.addView(board,new LinearLayout.LayoutParams(-1,0,1));Ui.gap(page,10);
        LinearLayout bar=Ui.row(this);
        undo=Ui.button(this,"撤销",Ui.INK,Ui.WHITE);clear=Ui.button(this,"清空",Ui.INK,Ui.WHITE);
        save=Ui.button(this,"保存蒙版图",Ui.LILAC,Ui.INK);
        bar.addView(undo);Ui.gap(bar,6);bar.addView(clear);Ui.gap(bar,6);Ui.flex(bar,save);page.addView(bar);
        setContentView(page);
        undo.setOnClickListener(v->{if(boxes.length>=4)boxes=Arrays.copyOf(boxes,boxes.length-4);update();});
        clear.setOnClickListener(v->{boxes=new int[0];update();});
        save.setOnClickListener(v->store());update();
        Library.worker.execute(()->{
            try{
                if(Library.marked(this,getIntent().getData()))throw new java.io.IOException("请先还原这张图，再添加蒙版");
                Bitmap src=Library.read(this,getIntent().getData());
                int w=src.getWidth(),h=src.getHeight();
                float scale=Math.min(1f,2048f/Math.max(w,h));
                Bitmap image=Bitmap.createScaledBitmap(src,Math.max(1,Math.round(w*scale)),Math.max(1,Math.round(h*scale)),true);
                if(image!=src)src.recycle();
                runOnUiThread(()->{if(isDestroyed())return;board.w=w;board.h=h;board.image=image;update();});
            }catch(Exception e){runOnUiThread(()->{Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show();finish();});}
        });
    }
    protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putIntArray("boxes",boxes);}
    public void onBackPressed(){if(!busy)super.onBackPressed();}
    void update(){
        boolean enabled=!busy && boxes.length>0 && board.image!=null;
        for(Button b:new Button[]{undo,clear,save}){b.setEnabled(enabled);b.setAlpha(enabled?1f:.45f);}
        if(board.image!=null)hint.setText(busy?"正在保存…":"拖动框选要混淆的区域  ·  已选 "+boxes.length/4+" 处");
        board.invalidate();
    }
    void store(){
        if(busy||boxes.length==0)return;
        busy=true;update();
        Library.worker.execute(()->{
            try{
                Library.convert(this,getIntent().getData(),false,boxes);
                runOnUiThread(()->{setResult(RESULT_OK);finish();});
            }catch(Exception e){runOnUiThread(()->{busy=false;update();hint.setText("保存失败，请重试");});}
        });
    }
    final class Board extends View{
        Bitmap image;int w,h;
        Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
        RectF bounds=new RectF(),drag;
        float sx,sy,scale;
        Board(){super(MaskEditor.this);}
        void box(Canvas c,RectF r){
            paint.setStyle(Paint.Style.FILL);paint.setColor(0x886b47a8);c.drawRect(r,paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Ui.d(getContext(),1.5f));paint.setColor(Color.WHITE);c.drawRect(r,paint);
        }
        protected void onDraw(Canvas c){
            if(image==null)return;
            scale=Math.min(getWidth()/(float)w,getHeight()/(float)h);
            float x=(getWidth()-w*scale)/2,y=(getHeight()-h*scale)/2;
            bounds.set(x,y,x+w*scale,y+h*scale);
            c.drawBitmap(image,null,bounds,paint);
            for(int i=0;i<boxes.length;i+=4){
                float l=x+boxes[i]*scale,t=y+boxes[i+1]*scale;
                box(c,new RectF(l,t,l+boxes[i+2]*scale,t+boxes[i+3]*scale));
            }
            if(drag!=null)box(c,drag);
        }
        public boolean onTouchEvent(MotionEvent e){
            if(image==null||busy||scale<=0)return false;
            float x=Math.max(bounds.left,Math.min(bounds.right,e.getX())),y=Math.max(bounds.top,Math.min(bounds.bottom,e.getY()));
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:
                    sx=x;sy=y;drag=new RectF(x,y,x,y);break;
                case MotionEvent.ACTION_MOVE:
                case MotionEvent.ACTION_UP:
                    if(drag==null)return true;
                    drag.set(sx,sy,x,y);drag.sort();
                    if(e.getActionMasked()==MotionEvent.ACTION_UP){
                        int i=boxes.length;int[] a=Arrays.copyOf(boxes,i+4);
                        a[i]=(int)((drag.left-bounds.left)/scale);a[i+1]=(int)((drag.top-bounds.top)/scale);
                        a[i+2]=Math.min(w,(int)Math.ceil((drag.right-bounds.left)/scale))-a[i];
                        a[i+3]=Math.min(h,(int)Math.ceil((drag.bottom-bounds.top)/scale))-a[i+1];
                        boolean ok=drag.width()>=Ui.d(getContext(),3)&&drag.height()>=Ui.d(getContext(),3)&&Codec.valid(a,w,h);
                        if(ok)boxes=a;drag=null;update();if(!ok)hint.setText("选区太小或已达上限，请重新框选");
                    }break;
                default:drag=null;
            }
            invalidate();return true;
        }
    }
}
