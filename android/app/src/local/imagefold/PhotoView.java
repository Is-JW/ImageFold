package local.imagefold;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.widget.ImageView;

final class PhotoView extends ImageView {
    interface Pager{void step(int direction);}
    final Matrix transform=new Matrix();
    final GestureDetector gestures;
    final ScaleGestureDetector pinch;
    float zoom=1,base=1,tx,ty,downX,downY;
    boolean multiple;
    PhotoView(Context c,Pager pager){
        super(c);setScaleType(ScaleType.MATRIX);setContentDescription("图片预览");
        gestures=new GestureDetector(c,new GestureDetector.SimpleOnGestureListener(){
            public boolean onDown(MotionEvent e){return true;}
            public boolean onDoubleTap(MotionEvent e){scaleTo(zoom>1?1:2.5f,e.getX(),e.getY());return true;}
            public boolean onScroll(MotionEvent a,MotionEvent b,float dx,float dy){
                if(zoom>1 && !pinch.isInProgress()){tx-=dx;ty-=dy;apply();}return true;
            }
        });
        pinch=new ScaleGestureDetector(c,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
            public boolean onScale(ScaleGestureDetector d){scaleTo(zoom*d.getScaleFactor(),d.getFocusX(),d.getFocusY());return true;}
        });
        pinch.setQuickScaleEnabled(false);
        setOnTouchListener((v,e)->{
            int action=e.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN){downX=e.getX();downY=e.getY();multiple=false;}
            if(action==MotionEvent.ACTION_POINTER_DOWN)multiple=true;
            pinch.onTouchEvent(e);gestures.onTouchEvent(e);
            if(action==MotionEvent.ACTION_UP && !multiple && zoom==1){
                float dx=e.getX()-downX,dy=e.getY()-downY;
                if(Math.abs(dx)>Ui.d(c,45) && Math.abs(dx)>1.3f*Math.abs(dy))pager.step(dx<0?1:-1);
            }
            return true;
        });
    }
    void display(Bitmap b){setImageBitmap(b);reset();}
    protected void onSizeChanged(int w,int h,int oldW,int oldH){super.onSizeChanged(w,h,oldW,oldH);reset();}
    void reset(){
        if(getDrawable()==null||getWidth()==0||getHeight()==0)return;
        base=Math.min((float)getWidth()/getDrawable().getIntrinsicWidth(),(float)getHeight()/getDrawable().getIntrinsicHeight());
        zoom=1;tx=ty=0;apply();
    }
    void scaleTo(float value,float x,float y){
        float old=zoom;zoom=Math.max(1,Math.min(6,value));
        tx=x-(x-tx)*zoom/old;ty=y-(y-ty)*zoom/old;apply();
    }
    void apply(){
        if(getDrawable()==null)return;
        float w=getDrawable().getIntrinsicWidth()*base*zoom,h=getDrawable().getIntrinsicHeight()*base*zoom;
        tx=w<=getWidth()?(getWidth()-w)/2:Math.max(getWidth()-w,Math.min(0,tx));
        ty=h<=getHeight()?(getHeight()-h)/2:Math.max(getHeight()-h,Math.min(0,ty));
        transform.setScale(base*zoom,base*zoom);transform.postTranslate(tx,ty);setImageMatrix(transform);
    }
}