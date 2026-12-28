package local.imagefold;

import android.content.Context;
import android.widget.Switch;

final class DisplayMode extends Switch {
    DisplayMode(Context context) {
        super(context);
        setText("解密预览");
        setTextOn("解密");
        setTextOff("乱序");
        setShowText(false);
        setMinHeight(Ui.d(context,44));
        int[][] states={{android.R.attr.state_checked},{}};
        setThumbTintList(new android.content.res.ColorStateList(states,new int[]{Ui.ACCENT,0xff81798a}));
        setTrackTintList(new android.content.res.ColorStateList(states,new int[]{Ui.LILAC,0xffc7c0cc}));
        setSwitchPadding((int)(12*getResources().getDisplayMetrics().density));
        sync();
    }

    void sync() {
        setChecked(getContext().getSharedPreferences("viewer",0).getBoolean("restore",true));
    }

    void onChange(Runnable update) {
        setOnCheckedChangeListener((button,checked)->{
            getContext().getSharedPreferences("viewer",0).edit().putBoolean("restore",checked).apply();
            update.run();
        });
    }
}
