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
    static ThemeColors theme=ThemeColors.from(null);
    static ThemeColors gameTheme(Context c){
        android.content.SharedPreferences p=SettingsReceiver.prefs(c);
        return ThemeColors.overlay(p.getString(ThemeColors.KEY,null),p.getString(ThemeColors.GAME_MODE,ThemeColors.DARK),light(c));
    }
    static int transparency(Context c,boolean live){
        return ThemeColors.transparency(SettingsReceiver.prefs(c).getInt(live?ThemeColors.HUD_CLEAR:ThemeColors.CARD_CLEAR,
            live?ThemeColors.DEFAULT_HUD:ThemeColors.DEFAULT_CARD));
    }
    static boolean light(Context c){
        int mask=c.getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        return ThemeColors.useLight(SettingsReceiver.prefs(c).getString(ThemeColors.MODE,ThemeColors.DARK),
            mask==android.content.res.Configuration.UI_MODE_NIGHT_YES);
    }
    static void loadTheme(android.app.Activity c){
        boolean preview=c instanceof Preview&&c.getIntent().getBooleanExtra("preview",false);
        theme=preview?gameTheme(c):ThemeColors.from(SettingsReceiver.prefs(c).getString(ThemeColors.KEY,null),light(c));
        android.view.Window window=c.getWindow();
        window.setStatusBarColor(theme.canvas);window.setNavigationBarColor(theme.canvas);
        View decor=window.getDecorView();
        int flags=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        decor.setSystemUiVisibility((decor.getSystemUiVisibility()&~flags)|(theme.light?flags:0));
        decor.setBackgroundColor(theme.canvas);
    }
    // Update already visible overlays without rebuilding the chart or changing playback.
    static void recolor(View view,ThemeColors previous){
        if(view instanceof TextView){
            TextView text=(TextView)view;
            text.setTextColor(theme.remap(text.getCurrentTextColor(),previous));
            if(text instanceof EditText)text.setHintTextColor(theme.secondary);
            if(text.isSelected()&&text.getBackground() instanceof RippleDrawable)button(text,true);
        }
        if(view instanceof Switch)tint((Switch)view);
        if(view instanceof SeekBar)tint((SeekBar)view);
        Drawable shape=view.getBackground();
        if(shape instanceof RippleDrawable){
            RippleDrawable ripple=(RippleDrawable)shape;
            ripple.setColor(ColorStateList.valueOf(theme.light?0x16000000:0x28ffffff));
            if(ripple.getNumberOfLayers()>0)shape=ripple.getDrawable(0);
        }
        if(shape instanceof GradientDrawable){
            GradientDrawable bg=(GradientDrawable)shape;
            if(bg.getColor()!=null)bg.setColor(theme.remap(bg.getColor().getDefaultColor(),previous));
        }
        if(view instanceof android.view.ViewGroup){
            android.view.ViewGroup group=(android.view.ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++)recolor(group.getChildAt(i),previous);
        }
        view.invalidate();
    }
    // A narrow halo supports labels over busy backgrounds. It never lowers text opacity.
    static void protectText(View v,int transparency){
        if(v instanceof TextView && v.getBackground()==null){
            TextView text=(TextView)v;
            int color=theme.halo(transparency);
            text.setShadowLayer(color==0?0:dp(v,2),0,0,color);
        }else if(v instanceof android.view.ViewGroup){
            android.view.ViewGroup group=(android.view.ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++)protectText(group.getChildAt(i),transparency);
        }
    }
    private static final int[][] STATES={{android.R.attr.state_checked},{}};
    private static int dp(View v,int n){
        return Math.round(v.getResources().getDisplayMetrics().density*n);
    }
    static GradientDrawable shape(View v,int fill,int edge,int radius){
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(fill);bg.setCornerRadius(dp(v,radius));
        if(edge!=0) bg.setStroke(Math.max(1,theme.light?dp(v,1):dp(v,1)/2),edge);
        return bg;
    }
    static void interactive(View v,int fill,int edge,int radius){
        if(theme.light && (edge==theme.edge || (edge==0 && (fill==theme.control||fill==theme.active))))
            edge=theme.soft?0xffabb9c4:0xffbac1c2;
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(theme.light?0x16000000:0x28ffffff),shape(v,fill,edge,radius),null));
    }
    static void button(TextView v,boolean selected){
        v.setSelected(selected);
        boolean pastel=selected&&theme.light&&!theme.soft;
        v.setTextColor(pastel?theme.accent:selected?theme.inset:theme.ink);
        interactive(v,pastel?theme.active:selected?theme.accent:theme.control,pastel?theme.track:selected?0:theme.edge,10);
    }
    static void tint(Switch sw){
        sw.setShowText(false);
        sw.setThumbTintList(new ColorStateList(STATES,new int[]{theme.accent,theme.light?0xff72809a:0xffa7b6c9}));
        sw.setTrackTintList(new ColorStateList(STATES,new int[]{theme.track,theme.bar}));
        sw.setSwitchPadding(dp(sw,10));
    }
    static void tint(SeekBar slider){
        slider.setProgressTintList(ColorStateList.valueOf(theme.accent));
        slider.setThumbTintList(ColorStateList.valueOf(theme.accent));
        slider.setProgressBackgroundTintList(ColorStateList.valueOf(theme.bar));
    }
    static final class Mark extends View {
        private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        Mark(Context c){super(c);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onDraw(Canvas canvas){
            float u=Math.min(getWidth(),getHeight())/32f;
            canvas.save();
            canvas.translate((getWidth()-32*u)/2,(getHeight()-32*u)/2);
            canvas.scale(u,u);
            pen.setColor(theme.accent);
            canvas.drawRoundRect(1,12,6,25,2,2,pen);
            canvas.drawRoundRect(9,5,14,28,2,2,pen);
            canvas.drawRoundRect(17,10,22,23,2,2,pen);
            canvas.drawRoundRect(25,12,30,27,2,2,pen);
            pen.setColor(theme.gold);
            canvas.drawRoundRect(25,4,30,9,2,2,pen);
            canvas.restore();
        }
    }
}
