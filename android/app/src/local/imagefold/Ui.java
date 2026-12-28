package local.imagefold;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

final class Ui {
    static final int PAPER=0xfff6f4f0, INK=0xff26232c, SUB=0xff686370,
        LILAC=0xffdfd2ff, ACCENT=0xff5e408e, SOFT=0xffeae5ec, WHITE=0xffffffff, NIGHT=0xff19171e;
    static int d(Context c,float v){return Math.round(c.getResources().getDisplayMetrics().density*v);}
    static GradientDrawable shape(Context c,int color,int r){
        GradientDrawable bg=new GradientDrawable(); bg.setColor(color); bg.setCornerRadius(d(c,r));return bg;
    }
    static TextView label(Context c,String s,int size,int color,boolean bold){
        TextView t=new TextView(c);t.setText(s);t.setTextSize(size);t.setTextColor(color);
        t.setTypeface(Typeface.create("sans-serif"+(bold?"-medium":""),Typeface.NORMAL));return t;
    }
    static Button button(Context c,String s,int bg,int fg){
        Button b=new Button(c);b.setText(s);b.setAllCaps(false);b.setTextSize(14);b.setMinWidth(0);b.setMinimumWidth(0);
        b.setMinHeight(0);b.setMinimumHeight(d(c,44));b.setPadding(d(c,12),0,d(c,12),0);
        paint(b,bg,fg);return b;
    }
    static void paint(Button b,int bg,int fg){
        b.setTextColor(fg);b.setStateListAnimator(null);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x229988bb),shape(b.getContext(),bg,16),null));
    }
    static void page(Activity a,boolean dark){
        int color=dark?NIGHT:PAPER;a.getWindow().setStatusBarColor(color);a.getWindow().setNavigationBarColor(color);
        a.getWindow().getDecorView().setSystemUiVisibility(dark?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    }
    static LinearLayout row(Context c){LinearLayout r=new LinearLayout(c);r.setGravity(Gravity.CENTER_VERTICAL);return r;}
    static void flex(LinearLayout r,View v){r.addView(v,new LinearLayout.LayoutParams(0,-2,1));}
    static void gap(LinearLayout r,int n){Space s=new Space(r.getContext());int px=d(r.getContext(),n);r.addView(s,px,px);}
    static void pad(View v,int x,int y){int a=d(v.getContext(),x),b=d(v.getContext(),y);v.setPadding(a,b,a,b);}
}