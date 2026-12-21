package app.keyscope.rhythm;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.*;
import android.view.View;
import android.widget.*;

/** Shared programmatic styles. The overlay must work with Malody's Resources. */
final class Appearance {
    static final int CANVAS=0xff0a1019, SURFACE=0xff141e2b, EDGE=0xff283749;
    static final int INSET=0xff0c1521, CONTROL=0xff223246, ACTIVE=0xff153c39;
    static final int INK=0xfff2f6fb, SECONDARY=0xffaabbd0, MINT=0xff69e4c0, GOLD=0xffffd08a;
    private static final int[][] STATES={{android.R.attr.state_checked},{}};
    private static int dp(View v,int n){
        return Math.round(v.getResources().getDisplayMetrics().density*n);
    }
    static GradientDrawable shape(View v,int fill,int edge,int radius){
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(fill);bg.setCornerRadius(dp(v,radius));
        if(edge!=0) bg.setStroke(Math.max(1,dp(v,1)/2),edge);
        return bg;
    }
    static void interactive(View v,int fill,int edge,int radius){
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x28ffffff),shape(v,fill,edge,radius),null));
    }
    static void button(TextView v,boolean selected){
        v.setSelected(selected);
        v.setTextColor(selected?INSET:INK);
        interactive(v,selected?MINT:CONTROL,selected?0:0xff31445a,10);
    }
    static void tint(Switch sw){
        sw.setShowText(false);
        sw.setThumbTintList(new ColorStateList(STATES,new int[]{MINT,0xffa7b6c9}));
        sw.setTrackTintList(new ColorStateList(STATES,new int[]{0xff286654,0xff3a4759}));
        sw.setSwitchPadding(dp(sw,10));
    }
    static void tint(SeekBar slider){
        slider.setProgressTintList(ColorStateList.valueOf(MINT));
        slider.setThumbTintList(ColorStateList.valueOf(MINT));
        slider.setProgressBackgroundTintList(ColorStateList.valueOf(0xff39495c));
    }
    static final class Mark extends View {
        private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        Mark(Context c){super(c);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onDraw(Canvas canvas){
            float u=Math.min(getWidth(),getHeight())/32f;
            canvas.save();
            canvas.translate((getWidth()-32*u)/2,(getHeight()-32*u)/2);
            canvas.scale(u,u);
            pen.setColor(MINT);
            canvas.drawRoundRect(1,12,6,25,2,2,pen);
            canvas.drawRoundRect(9,5,14,28,2,2,pen);
            canvas.drawRoundRect(17,10,22,23,2,2,pen);
            canvas.drawRoundRect(25,12,30,27,2,2,pen);
            pen.setColor(GOLD);
            canvas.drawRoundRect(25,4,30,9,2,2,pen);
            canvas.restore();
        }
    }
}
